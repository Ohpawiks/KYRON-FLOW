package org.kyronflow

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.Image
import android.media.ImageReader
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

/**
 * Sequential video decoder used by the interpolation preview.
 *
 * MediaExtractor supplies compressed samples in decode order. MediaCodec
 * reorders decoded video frames for presentation; BufferInfo.presentationTimeUs
 * is retained as the timestamp for every captured image. The decoder stops as
 * soon as it has the two presentation frames bracketing the requested time.
 *
 * The decoder renders into an ImageReader Surface, then converts the captured
 * YUV_420_888 image into a small ARGB bitmap for the CPU interpolation engine.
 * Some device decoders do not support this Surface/ImageReader combination;
 * callers should retain a fallback path for those devices.
 */
internal object MediaCodecFrameDecoder {

    data class DecodedFrame(
        val bitmap: Bitmap,
        val presentationTimeUs: Long
    )

    data class DecodedPair(
        val first: DecodedFrame,
        val second: DecodedFrame
    )

    suspend fun decodeAround(
        context: Context,
        uri: Uri,
        requestedTimeMs: Long,
        maxDimension: Int
    ): DecodedPair = withContext(Dispatchers.IO) {
        require(maxDimension in 64..1280) {
            "Processing dimension must be between 64 and 1280 pixels"
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var imageReader: ImageReader? = null
        var callbackThread: HandlerThread? = null
        var codecStarted = false
        var previousFrame: DecodedFrame? = null
        var latestFrame: DecodedFrame? = null

        try {
            extractor.setDataSource(context, uri, null)

            var videoTrack = -1
            var videoFormat: MediaFormat? = null
            for (trackIndex in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(trackIndex)
                val mime = runCatching {
                    candidate.getString(MediaFormat.KEY_MIME)
                }.getOrNull()
                if (mime?.startsWith("video/") == true) {
                    videoTrack = trackIndex
                    videoFormat = candidate
                    break
                }
            }

            require(videoTrack >= 0 && videoFormat != null) {
                "The selected file does not contain a supported video track"
            }

            val format = videoFormat
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("The video track has no MIME type")
            val width = format.getInteger(MediaFormat.KEY_WIDTH)
            val height = format.getInteger(MediaFormat.KEY_HEIGHT)
            val sourcePixels = width.toLong() * height.toLong()
            require(width > 0 && height > 0 && sourcePixels <= MAX_SOURCE_PIXELS) {
                "This video resolution is too large for the current preview decoder"
            }

            val targetTimeUs = requestedTimeMs
                .coerceAtLeast(0L)
                .coerceAtMost(Long.MAX_VALUE / 1_000L) * 1_000L
            extractor.selectTrack(videoTrack)
            // Start from the nearest preceding keyframe, not the beginning of
            // the file, then decode forward until the requested PTS is bracketed.
            extractor.seekTo(targetTimeUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val reader = ImageReader.newInstance(
                width,
                height,
                ImageFormat.YUV_420_888,
                IMAGE_READER_MAX_IMAGES
            )
            imageReader = reader
            val imageReady = Semaphore(0)
            val thread = HandlerThread("KyronFlowFrameCapture").apply { start() }
            callbackThread = thread
            reader.setOnImageAvailableListener(
                { imageReady.release() },
                Handler(thread.looper)
            )

            // On Android 10+, explicitly disable Surface frame dropping. This
            // decoder consumes each output before requesting the next one, but
            // the platform may otherwise discard queued frames to catch up.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                format.setInteger(MediaFormat.KEY_ALLOW_FRAME_DROP, 0)
            }

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, reader.surface, null, 0)
            decoder.start()
            codecStarted = true

            val inputInfo = MediaCodec.BufferInfo()
            var inputEnded = false
            var outputEnded = false

            while (!outputEnded) {
                currentCoroutineContext().ensureActive()

                if (!inputEnded) {
                    val inputIndex = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inputIndex >= 0) {
                        val inputBuffer = decoder.getInputBuffer(inputIndex)
                            ?: throw IllegalStateException("Decoder returned an empty input buffer")
                        inputBuffer.clear()
                        val sampleSize = extractor.readSampleData(inputBuffer, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(
                                inputIndex,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputEnded = true
                        } else {
                            val sampleTimeUs = extractor.sampleTime
                            val codecFlags = mapSampleFlagsToCodecFlags(extractor.sampleFlags)
                            decoder.queueInputBuffer(
                                inputIndex,
                                0,
                                sampleSize,
                                sampleTimeUs.coerceAtLeast(0L),
                                codecFlags
                            )
                            extractor.advance()
                        }
                    }
                }

                val outputIndex = decoder.dequeueOutputBuffer(inputInfo, CODEC_TIMEOUT_US)
                when {
                    outputIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> Unit
                    outputIndex >= 0 -> {
                        val presentationTimeUs = inputInfo.presentationTimeUs
                        val flags = inputInfo.flags
                        val hasVideoFrame = inputInfo.size > 0 &&
                            flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0

                        if (hasVideoFrame) {
                            decoder.releaseOutputBuffer(outputIndex, true)
                            awaitImage(imageReady)
                            val image = reader.acquireNextImage()
                                ?: throw IllegalStateException(
                                    "Decoder signalled an image but no frame was available"
                                )
                            val bitmap = try {
                                imageToBitmap(image, maxDimension)
                            } finally {
                                image.close()
                            }

                            val currentFrame = DecodedFrame(bitmap, presentationTimeUs)
                            val previousLatest = latestFrame
                            if (presentationTimeUs < 0L ||
                                (previousLatest != null &&
                                    presentationTimeUs <= previousLatest.presentationTimeUs)
                            ) {
                                bitmap.recycle()
                            } else {
                                previousFrame?.bitmap?.recycle()
                                previousFrame = previousLatest
                                latestFrame = currentFrame

                                val frameBeforeTarget = previousFrame
                                if (frameBeforeTarget != null &&
                                    currentFrame.presentationTimeUs >= targetTimeUs
                                ) {
                                    val result = DecodedPair(frameBeforeTarget, currentFrame)
                                    previousFrame = null
                                    latestFrame = null
                                    return@withContext result
                                }
                            }
                        } else {
                            decoder.releaseOutputBuffer(outputIndex, false)
                        }

                        if (flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputEnded = true
                        }
                    }
                }
            }

            val first = previousFrame
                ?: throw IllegalStateException("The video contains fewer than two decodable frames")
            val second = latestFrame
                ?: throw IllegalStateException("The video contains fewer than two decodable frames")
            val result = DecodedPair(first, second)
            previousFrame = null
            latestFrame = null
            result
        } finally {
            previousFrame?.bitmap?.recycle()
            latestFrame?.bitmap?.recycle()
            if (codecStarted) {
                runCatching { codec?.stop() }
            }
            runCatching { codec?.release() }
            runCatching { imageReader?.close() }
            runCatching { extractor.release() }
            callbackThread?.quitSafely()
        }
    }

    /**
     * MediaExtractor and MediaCodec use different bit values for partial-frame
     * flags. Never forward extractor flags verbatim: ENCRYPTED (0x2) would be
     * misread as CODEC_CONFIG, and PARTIAL_FRAME (0x4) would be misread as EOS.
     */
    private fun mapSampleFlagsToCodecFlags(sampleFlags: Int): Int {
        require(sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0) {
            "Encrypted video samples are not supported by this preview decoder"
        }

        var codecFlags = if (
            sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
        ) {
            MediaCodec.BUFFER_FLAG_KEY_FRAME
        } else {
            0
        }

        if (sampleFlags and PARTIAL_FRAME_SAMPLE_FLAG != 0) {
            check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                "Partial video samples require Android 8.0 or newer"
            }
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return codecFlags
    }

    private suspend fun awaitImage(imageReady: Semaphore) {
        val deadline = SystemClock.uptimeMillis() + IMAGE_TIMEOUT_MS
        while (!imageReady.tryAcquire(100L, TimeUnit.MILLISECONDS)) {
            currentCoroutineContext().ensureActive()
            if (SystemClock.uptimeMillis() >= deadline) {
                throw IllegalStateException("Timed out waiting for the decoded video frame")
            }
        }
    }

    private fun imageToBitmap(
        image: Image,
        maxDimension: Int
    ): Bitmap {
        require(image.format == ImageFormat.YUV_420_888) {
            "The video decoder returned an unsupported image format"
        }
        val crop = image.cropRect
        val sourceWidth = crop.width()
        val sourceHeight = crop.height()
        require(sourceWidth > 0 && sourceHeight > 0) {
            "The video decoder returned an empty image"
        }

        val scale = min(
            1f,
            maxDimension.toFloat() / max(sourceWidth, sourceHeight).toFloat()
        )
        val outputWidth = (sourceWidth * scale).toInt().coerceAtLeast(1)
        val outputHeight = (sourceHeight * scale).toInt().coerceAtLeast(1)

        val planes = image.planes
        require(planes.size >= 3) { "The video decoder returned incomplete YUV planes" }
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]
        val yBuffer = yPlane.buffer.duplicate()
        val uBuffer = uPlane.buffer.duplicate()
        val vBuffer = vPlane.buffer.duplicate()

        val pixels = IntArray(outputWidth * outputHeight)
        for (outY in 0 until outputHeight) {
            val sourceY = crop.top +
                (outY.toLong() * sourceHeight / outputHeight).toInt()
            for (outX in 0 until outputWidth) {
                val sourceX = crop.left +
                    (outX.toLong() * sourceWidth / outputWidth).toInt()

                val yIndex = sourceY * yPlane.rowStride +
                    sourceX * yPlane.pixelStride
                val chromaX = sourceX / 2
                val chromaY = sourceY / 2
                val uIndex = chromaY * uPlane.rowStride +
                    chromaX * uPlane.pixelStride
                val vIndex = chromaY * vPlane.rowStride +
                    chromaX * vPlane.pixelStride

                val y = (yBuffer.get(yIndex).toInt() and 0xFF) - 16
                val u = (uBuffer.get(uIndex).toInt() and 0xFF) - 128
                val v = (vBuffer.get(vIndex).toInt() and 0xFF) - 128
                val luminance = max(0, y) * 298

                val red = ((luminance + 409 * v + 128) shr 8).coerceIn(0, 255)
                val green = ((luminance - 100 * u - 208 * v + 128) shr 8)
                    .coerceIn(0, 255)
                val blue = ((luminance + 516 * u + 128) shr 8).coerceIn(0, 255)
                pixels[outY * outputWidth + outX] =
                    (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
            }
        }

        val bitmap = Bitmap.createBitmap(
            outputWidth,
            outputHeight,
            Bitmap.Config.ARGB_8888
        )
        bitmap.setPixels(pixels, 0, outputWidth, 0, 0, outputWidth, outputHeight)

        // MediaCodec applies crop and rotation when rendering to a Surface.
        // Do not rotate the ImageReader pixels a second time.
        return bitmap
    }

    private const val PARTIAL_FRAME_SAMPLE_FLAG = 4
    private const val CODEC_TIMEOUT_US = 10_000L
    private const val IMAGE_TIMEOUT_MS = 5_000L
    private const val IMAGE_READER_MAX_IMAGES = 2
    private const val MAX_SOURCE_PIXELS = 16_777_216L
}
