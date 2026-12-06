package org.kyronflow.ui.theme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val FlowColorScheme = darkColorScheme(
    primary = Color(0xFF68C4FF),
    onPrimary = Color(0xFF001D2E),
    secondary = Color(0xFF9AB8CF),
    background = Color(0xFF080C13),
    surface = Color(0xFF111925),
    surfaceVariant = Color(0xFF1A2735),
    onBackground = Color(0xFFF1F5FA),
    onSurface = Color(0xFFF1F5FA),
    onSurfaceVariant = Color(0xFF9BAABD),
    outline = Color(0xFF314254)
)

@Composable
fun KyronFlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FlowColorScheme,
        typography = Typography(),
        content = content
    )
}
