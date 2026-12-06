package org.kyronflow

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun PlaybackTimelineControls(
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    onTogglePlayback: () -> Unit
) {
    val hasDuration = durationMs > 0L
    val safeDuration = durationMs.coerceAtLeast(1L)
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableFloatStateOf(0f) }

    if (!isScrubbing) {
        scrubPosition = positionMs.coerceIn(0L, safeDuration).toFloat()
    }

    val visiblePosition = if (isScrubbing) {
        scrubPosition.toLong().coerceIn(0L, safeDuration)
    } else {
        positionMs.coerceIn(0L, safeDuration)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111925))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = "TIMELINE",
                color = Color(0xFF8FA4B8),
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.2.sp
            )
            Slider(
                value = visiblePosition.toFloat(),
                onValueChange = {
                    isScrubbing = true
                    scrubPosition = it
                },
                onValueChangeFinished = {
                    onSeek(scrubPosition.toLong().coerceIn(0L, durationMs.coerceAtLeast(0L)))
                    isScrubbing = false
                },
                valueRange = 0f..safeDuration.toFloat(),
                enabled = hasDuration,
                colors = SliderDefaults.colors(
                    thumbColor = Color(0xFF68C4FF),
                    activeTrackColor = Color(0xFF68C4FF),
                    inactiveTrackColor = Color(0xFF314254)
                )
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    formatDuration(visiblePosition),
                    color = Color(0xFFEAF4FC),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    formatDuration(durationMs),
                    color = Color(0xFF8999AA),
                    fontSize = 11.sp
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onSeek(clampSeekPosition(positionMs - 1_000L, durationMs))
                    },
                    enabled = hasDuration,
                    modifier = Modifier.weight(1f).height(40.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1A2735),
                        contentColor = Color(0xFFEAF4FC)
                    )
                ) {
                    Text("−1s", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onTogglePlayback,
                    enabled = hasDuration,
                    modifier = Modifier.weight(1.25f).height(40.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF68C4FF),
                        contentColor = Color(0xFF001D2E)
                    )
                ) {
                    Text(
                        if (isPlaying) "PAUSE" else "PLAY",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Button(
                    onClick = {
                        onSeek(clampSeekPosition(positionMs + 1_000L, durationMs))
                    },
                    enabled = hasDuration,
                    modifier = Modifier.weight(1f).height(40.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1A2735),
                        contentColor = Color(0xFFEAF4FC)
                    )
                ) {
                    Text("+1s", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

internal fun clampSeekPosition(positionMs: Long, durationMs: Long): Long {
    return positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
}
