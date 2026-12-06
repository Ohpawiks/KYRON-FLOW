package org.kyronflow

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

/**
 * Android adapter that samples two nearby decoded video frames and runs the
 * in-app motion-estimation/interpolation pipeline.
 *
 * MediaMetadataRetriever is used for this first functional preview path. It is
 * convenient, but it is not the final high-throughput sequential decoder; the
 * export pipeline should move to MediaExtractor/MediaCodec.
 */
internal object VideoInterpolationProcessor {

    data class Result(
        val bitmap: Bitmap,
        val firstFrameTimeMs: Long,
        val secondFrameTimeMs: Long,
        val processingWidth: Int,
        val processingHeight: Int
    )

    suspend fun generateMidpoint(
        context: Context,
        uri: Uri,
        requestedTimeMs: Long,
        frameIntervalMs: Long? = null,
        maxDimension: Int = MAX_PROCESSING_DIMENSION
    ): Result = withContext(Dispatchers.IO) {
        require(frameIntervalMs == null || frameIntervalMs in 1L..1_000L) {
            "Frame interval must be between 1 and 1000 ms"
        }
        require(maxDimension in 64..1280) { "Processing dimension must be between 64 and 1280 pixels" }

        val effectiveFrameIntervalMs = frameIntervalMs ?: detectFrameIntervalMs(context, uri)
        val retriever = MediaMetadataRetriever()
        var firstBitmap: Bitmap? = null
        var secondBitmap: Bitmap? = null
        try {
            retriever.setDataSource(context, uri)

            val durationMs = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull()?.coerceAtLeast(0L)
            val safeLatestStart = Long.MAX_VALUE / 1_000L - effectiveFrameIntervalMs
            val requestedStart = requestedTimeMs.coerceIn(0L, safeLatestStart)
            val firstTimeMs = if (durationMs != null && durationMs > 0L) {
                requestedStart.coerceAtMost((durationMs - effectiveFrameIntervalMs).coerceAtLeast(0L))
            } else {
                requestedStart
            }
            val secondTimeMs = if (durationMs != null && durationMs > 0L) {
                (firstTimeMs + effectiveFrameIntervalMs).coerceAtMost(durationMs)
            } else {
                firstTimeMs + effectiveFrameIntervalMs
            }

            val metadataWidth = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
            )?.toIntOrNull()?.coerceAtLeast(1) ?: maxDimension
            val metadataHeight = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
            )?.toIntOrNull()?.coerceAtLeast(1) ?: maxDimension
            val rotation = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION
            )?.toIntOrNull() ?: 0
            val rotated = rotation == 90 || rotation == 270
            val sourceWidth = if (rotated) metadataHeight else metadataWidth
            val sourceHeight = if (rotated) metadataWidth else metadataHeight
            val scale = min(
                1f,
                maxDimension.toFloat() / maxOf(sourceWidth, sourceHeight).toFloat()
            )
            val targetWidth = (sourceWidth * scale).toInt().coerceAtLeast(1)
            val targetHeight = (sourceHeight * scale).toInt().coerceAtLeast(1)

            val firstFrame = decodeFrame(
                retriever,
                firstTimeMs * 1_000L,
                targetWidth,
                targetHeight,
                maxDimension
            )
            firstBitmap = firstFrame
            val secondFrame = decodeFrame(
                retriever,
                secondTimeMs * 1_000L,
                targetWidth,
                targetHeight,
                maxDimension
            )
            secondBitmap = secondFrame

            require(firstFrame.width == secondFrame.width &&
                firstFrame.height == secondFrame.height
            ) {
                "The video decoder returned frames with different dimensions"
            }

            val width = firstFrame.width
            val height = firstFrame.height
            val pixelCount = width * height
            val firstPixels = IntArray(pixelCount)
            val secondPixels = IntArray(pixelCount)
            firstFrame.getPixels(firstPixels, 0, width, 0, 0, width, height)
            secondFrame.getPixels(secondPixels, 0, width, 0, 0, width, height)

            val motion = BlockMotionEstimator.estimate(
                first = firstPixels,
                second = secondPixels,
                width = width,
                height = height,
                blockSize = DEFAULT_BLOCK_SIZE,
                searchRadius = DEFAULT_SEARCH_RADIUS
            )
            val interpolatedPixels = MotionCompensatedFrameInterpolator.interpolate(
                first = firstPixels,
                second = secondPixels,
                motionField = motion,
                timestamp = 0.5f
            )

            val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            output.setPixels(interpolatedPixels, 0, width, 0, 0, width, height)

            Result(
                bitmap = output,
                firstFrameTimeMs = firstTimeMs,
                secondFrameTimeMs = secondTimeMs,
                processingWidth = width,
                processingHeight = height
            )
        } finally {
            firstBitmap?.recycle()
            secondBitmap?.recycle()
            retriever.release()
        }
    }


    private fun detectFrameIntervalMs(context: Context, uri: Uri): Long {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            var frameRate: Int? = null
            for (trackIndex in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(trackIndex)
                val mime = runCatching { format.getString(MediaFormat.KEY_MIME) }.getOrNull()
                if (mime?.startsWith("video/") == true) {
                    frameRate = runCatching {
                        format.getInteger(MediaFormat.KEY_FRAME_RATE)
                    }.getOrNull()
                    if (frameRate != null) break
                }
            }
            VideoFrameTiming.intervalMillis(frameRate)
        } catch (_: Exception) {
            VideoFrameTiming.intervalMillis(null)
        } finally {
            extractor.release()
        }
    }

    private fun decodeFrame(
        retriever: MediaMetadataRetriever,
        timeUs: Long,
        targetWidth: Int,
        targetHeight: Int,
        maxDimension: Int
    ): Bitmap {
        val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST,
                targetWidth,
                targetHeight
            )
        } else {
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
        } ?: throw IllegalStateException("Could not decode a video frame")

        val scale = min(
            1f,
            maxDimension.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
        )
        val scaledWidth = (decoded.width * scale).toInt().coerceAtLeast(1)
        val scaledHeight = (decoded.height * scale).toInt().coerceAtLeast(1)
        val needsArgbCopy = decoded.config != Bitmap.Config.ARGB_8888

        if (scaledWidth == decoded.width && scaledHeight == decoded.height && !needsArgbCopy) {
            return decoded
        }

        val scaled = Bitmap.createScaledBitmap(decoded, scaledWidth, scaledHeight, true)
        val argb: Bitmap = if (scaled.config == Bitmap.Config.ARGB_8888) {
            scaled
        } else {
            scaled.copy(Bitmap.Config.ARGB_8888, false)
                ?: throw IllegalStateException("Could not convert decoded frame to ARGB_8888")
        }
        if (argb !== scaled) scaled.recycle()
        if (decoded !== scaled) decoded.recycle()
        return argb
    }

    private const val MAX_PROCESSING_DIMENSION = 480
    private const val DEFAULT_BLOCK_SIZE = 8
    private const val DEFAULT_SEARCH_RADIUS = 4
}
