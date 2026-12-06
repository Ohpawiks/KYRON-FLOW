package org.kyronflow

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import org.kyronflow.ui.theme.KyronFlowTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            KyronFlowTheme {
                KyronFlowHome()
            }
        }
    }
}

private data class VideoInfo(
    val durationMs: Long,
    val width: Int,
    val height: Int
)

@Composable
@OptIn(UnstableApi::class)
private fun KyronFlowHome() {
    val context = LocalContext.current
    var selectedUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var selectedName by rememberSaveable { mutableStateOf<String?>(null) }
    var videoInfo by remember { mutableStateOf<VideoInfo?>(null) }
    var playbackSpeed by rememberSaveable { mutableStateOf(1f) }
    var playheadMs by remember { mutableStateOf(0L) }
    var isPlaying by remember { mutableStateOf(false) }
    var generatedFrame by remember { mutableStateOf<VideoInterpolationProcessor.Result?>(null) }
    var isGenerating by remember { mutableStateOf(false) }
    var processingMessage by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()

    val latestGeneratedFrame by rememberUpdatedState(generatedFrame)

    DisposableEffect(Unit) {
        onDispose {
            latestGeneratedFrame?.bitmap?.recycle()
        }
    }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build()
    }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    LaunchedEffect(playbackSpeed) {
        exoPlayer.setPlaybackSpeed(playbackSpeed)
    }

    LaunchedEffect(exoPlayer, selectedUri) {
        playheadMs = 0L
        isPlaying = false
        while (true) {
            playheadMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            isPlaying = exoPlayer.isPlaying
            delay(200L)
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            generatedFrame?.bitmap?.recycle()
            generatedFrame = null
            processingMessage = null
            selectedUri = uri
            selectedName = resolveDisplayName(context, uri)
        }
    }

    LaunchedEffect(selectedUri) {
        val uri = selectedUri
        videoInfo = null

        if (uri == null) {
            exoPlayer.clearMediaItems()
        } else {
            exoPlayer.setMediaItem(MediaItem.fromUri(uri))
            exoPlayer.prepare()
            videoInfo = inspectVideo(context, uri)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF080C13)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Header()

            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                SectionEyebrow("PREVIEW MONITOR")
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(224.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF03060B)),
                    contentAlignment = Alignment.Center
                ) {
                    if (generatedFrame != null) {
                        Image(
                            bitmap = generatedFrame!!.bitmap.asImageBitmap(),
                            contentDescription = "Generated motion-compensated intermediate frame",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    } else if (selectedUri == null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("＋", color = Color(0xFF68C4FF), fontSize = 36.sp)
                            Text(
                                "No clip loaded",
                                color = Color(0xFFF1F5FA),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp
                            )
                            Text(
                                "Import a video to preview it here",
                                color = Color(0xFF8999AA),
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        AndroidView(
                            factory = { viewContext ->
                                PlayerView(viewContext).apply {
                                    this.player = exoPlayer
                                    useController = true
                                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                                }
                            },
                            update = { it.player = exoPlayer },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            PlaybackTimelineControls(
                positionMs = playheadMs,
                durationMs = videoInfo?.durationMs ?: 0L,
                isPlaying = isPlaying,
                onSeek = { position ->
                    val safePosition = clampSeekPosition(position, videoInfo?.durationMs ?: 0L)
                    exoPlayer.seekTo(safePosition)
                    playheadMs = safePosition
                },
                onTogglePlayback = {
                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    isPlaying = exoPlayer.isPlaying
                }
            )

            PlaybackSpeedControls(
                selectedSpeed = playbackSpeed,
                onSpeedChange = { playbackSpeed = it }
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = Color(0xFF111925)
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SectionEyebrow("CURRENT CLIP")
                        StatusPill(if (selectedUri == null) "EMPTY" else "LOADED")
                    }

                    Text(
                        text = selectedName ?: "Untitled project",
                        color = Color(0xFFF1F5FA),
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        InfoTile(
                            label = "DURATION",
                            value = videoInfo?.let { formatDuration(it.durationMs) }
                                ?: if (selectedUri == null) "—" else "Reading…",
                            modifier = Modifier.weight(1f)
                        )
                        InfoTile(
                            label = "RESOLUTION",
                            value = videoInfo?.let {
                                if (it.width > 0 && it.height > 0) {
                                    it.width.toString() + " × " + it.height.toString()
                                } else {
                                    "Unavailable"
                                }
                            } ?: if (selectedUri == null) "—" else "Reading…",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Button(
                        onClick = { videoPicker.launch(arrayOf("video/*")) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF68C4FF),
                            contentColor = Color(0xFF001D2E)
                        )
                    ) {
                        Text(
                            if (selectedUri == null) "IMPORT VIDEO" else "CHANGE VIDEO",
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionEyebrow("PROCESSING TOOLS")
                FeatureRow(
                    title = "Frame interpolation",
                    description = "Generate an in-between frame from the current clip position",
                    status = "CPU PREVIEW"
                )
                Button(
                    onClick = {
                        val uri = selectedUri ?: return@Button
                        val requestedTimeMs = playheadMs
                        exoPlayer.pause()
                        isPlaying = false
                        isGenerating = true
                        processingMessage = "Decoding nearby frames…"
                        coroutineScope.launch {
                            try {
                                val result = VideoInterpolationProcessor.generateMidpoint(
                                    context = context,
                                    uri = uri,
                                    requestedTimeMs = requestedTimeMs
                                )
                                if (selectedUri == uri) {
                                    generatedFrame?.bitmap?.recycle()
                                    generatedFrame = result
                                    processingMessage =
                                        "Created ${result.processingWidth} × ${result.processingHeight} frame using ${result.decoderDescription} · ${result.firstFrameTimeMs}–${result.secondFrameTimeMs} ms"
                                } else {
                                    result.bitmap.recycle()
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                if (selectedUri == uri) {
                                    processingMessage = error.message ?: "Frame interpolation failed"
                                }
                            } finally {
                                isGenerating = false
                            }
                        }
                    },
                    enabled = selectedUri != null && !isGenerating,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF68C4FF),
                        contentColor = Color(0xFF001D2E),
                        disabledContainerColor = Color(0xFF253344),
                        disabledContentColor = Color(0xFF8294A8)
                    )
                ) {
                    Text(
                        if (isGenerating) "GENERATING FRAME…" else "GENERATE INTERMEDIATE FRAME",
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                }
                if (generatedFrame != null) {
                    OutlinedButton(
                        onClick = {
                            generatedFrame?.bitmap?.recycle()
                            generatedFrame = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("RETURN TO SOURCE VIDEO")
                    }
                }
                processingMessage?.let { message ->
                    Text(
                        text = message,
                        color = Color(0xFF9FB3C7),
                        fontSize = 11.sp
                    )
                }
                FeatureRow(
                    title = "Motion blur",
                    description = "Add controllable directional blur",
                    status = "PLANNED"
                )
            }

            OutlinedButton(
                onClick = {},
                enabled = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    "EXPORT ENGINE — IN DEVELOPMENT",
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp
                )
            }

            Text(
                text = "KYRON FLOW  •  NATIVE ANDROID  •  BUILD 0.7.0",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                color = Color(0xFF657487),
                fontSize = 9.sp,
                letterSpacing = 1.sp
            )
        }
    }
}

@Composable
private fun Header() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "KYRON",
                    color = Color(0xFFF1F5FA),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 26.sp,
                    letterSpacing = 1.sp
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    "FLOW",
                    color = Color(0xFF68C4FF),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 26.sp,
                    letterSpacing = 1.sp
                )
            }
            Text(
                "MOBILE MOTION STUDIO",
                color = Color(0xFF8999AA),
                fontSize = 10.sp,
                letterSpacing = 1.5.sp
            )
        }
        StatusPill("BETA")
    }
}

@Composable
private fun SectionEyebrow(text: String) {
    Text(
        text = text,
        color = Color(0xFF8FA4B8),
        fontWeight = FontWeight.Bold,
        fontSize = 10.sp,
        letterSpacing = 1.4.sp
    )
}

@Composable
private fun StatusPill(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color(0xFF17334A)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            color = Color(0xFF8BD2FF),
            fontWeight = FontWeight.Bold,
            fontSize = 9.sp,
            letterSpacing = 0.8.sp
        )
    }
}

@Composable
private fun InfoTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF192535))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            label,
            color = Color(0xFF8294A8),
            fontSize = 9.sp,
            letterSpacing = 0.8.sp
        )
        Text(
            value,
            color = Color(0xFFEAF4FC),
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun FeatureRow(
    title: String,
    description: String,
    status: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF111925)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(38.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF68C4FF))
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    title,
                    color = Color(0xFFF1F5FA),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Text(
                    description,
                    color = Color(0xFF8999AA),
                    fontSize = 11.sp
                )
            }
            StatusPill(status)
        }
    }
}

private fun resolveDisplayName(context: Context, uri: Uri): String {
    val cursor = context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
    )
    return cursor?.use {
        if (it.moveToFirst()) {
            val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0) it.getString(index) else null
        } else {
            null
        }
    } ?: "Selected video"
}

private suspend fun inspectVideo(context: Context, uri: Uri): VideoInfo? =
    withContext(Dispatchers.IO) {
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                VideoInfo(
                    durationMs = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION
                    )?.toLongOrNull() ?: 0L,
                    width = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH
                    )?.toIntOrNull() ?: 0,
                    height = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT
                    )?.toIntOrNull() ?: 0
                )
            } finally {
                retriever.release()
            }
        }.getOrNull()
    }

internal fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs.coerceAtLeast(0L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L

    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
