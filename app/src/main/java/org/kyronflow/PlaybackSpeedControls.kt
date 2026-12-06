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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun PlaybackSpeedControls(
    selectedSpeed: Float,
    onSpeedChange: (Float) -> Unit
) {
    val speeds = listOf(0.25f, 0.5f, 1f, 2f)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111925))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "PREVIEW PLAYBACK SPEED",
                color = Color(0xFF8FA4B8),
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.2.sp
            )
            Text(
                text = "Slow down or speed up playback to inspect movement",
                color = Color(0xFF8999AA),
                fontSize = 11.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                speeds.forEach { speed ->
                    val selected = selectedSpeed == speed
                    Button(
                        onClick = { onSpeedChange(speed) },
                        modifier = Modifier.weight(1f).height(40.dp),
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) Color(0xFF68C4FF) else Color(0xFF1A2735),
                            contentColor = if (selected) Color(0xFF001D2E) else Color(0xFFEAF4FC)
                        )
                    ) {
                        Text(
                            text = if (speed == 1f) "1×" else "${speed}×",
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}
