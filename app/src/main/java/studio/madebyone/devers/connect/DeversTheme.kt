package studio.madebyone.devers.connect

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal val LocalGlass = staticCompositionLocalOf { true }

internal fun accentColor(value: String, dark: Boolean): Color {
    val neutral = if (dark) Color.White else DeversPalette.lightText
    val hex = value.uppercase(java.util.Locale.ROOT)
    if (hex == "#000000" || hex == "#FFFFFF") return neutral
    val parsed = if (hex.matches(Regex("#[0-9A-F]{6}")))
        Color(0xFF000000L or hex.substring(1).toLong(16)) else null
    if (parsed == null) return neutral
    // Keep colored text legible against light and dark surfaces.
    val target = if (dark) Color.White else Color.Black
    var adjusted: Color = parsed
    val backdrop = if (dark) Color(0xFF242429) else DeversPalette.lightRaised
    repeat(24) {
        val a = adjusted.luminance()
        val b = backdrop.luminance()
        if ((maxOf(a,b) + 0.05f) / (minOf(a,b) + 0.05f) < 4.5f) adjusted = lerp(adjusted, target, 0.12f)
    }
    return adjusted
}

@Composable
internal fun DeversTheme(dark: Boolean, accent: String, glass: Boolean, content: @Composable () -> Unit) {
    val primary = accentColor(accent, dark)
    val onPrimary = if (primary.luminance() > 0.179f) Color.Black else Color.White
    val ink = if (dark) DeversPalette.darkText else DeversPalette.lightText
    val surface = if (dark) Color(0xFF19191D) else Color.White
    val highlight = if (accent == "default") DeversPalette.darkAccent else primary
    val selected = lerp(surface, highlight, if (dark) 0.34f else 0.14f)
    val colors = if (dark) darkColorScheme(
        primary = primary, onPrimary = onPrimary, primaryContainer = selected, onPrimaryContainer = ink,
        secondary = primary, onSecondary = onPrimary, secondaryContainer = selected, onSecondaryContainer = ink,
        tertiary = primary, onTertiary = onPrimary, tertiaryContainer = selected, onTertiaryContainer = ink,
        background = DeversPalette.darkBackground, onBackground = ink,
        surface = surface, onSurface = ink, surfaceVariant = Color(0xFF242429),
        onSurfaceVariant = Color(0xFFB5B5C0), outline = Color(0xFF8A8A95), outlineVariant = Color(0xFF3D3D45),
        surfaceDim = DeversPalette.darkSurface, surfaceBright = Color(0xFF34343A),
        surfaceContainerLowest = Color(0xFF0C0C0E), surfaceContainerLow = Color(0xFF17171B),
        surfaceContainer = Color(0xFF1E1E23), surfaceContainerHigh = Color(0xFF29292F),
        surfaceContainerHighest = Color(0xFF34343A),
        inverseSurface = DeversPalette.lightRaised, inverseOnSurface = DeversPalette.lightText, inversePrimary = accentColor(accent, false),
        error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF601410), onErrorContainer = Color(0xFFFFDAD6)
    ) else lightColorScheme(
        primary = primary, onPrimary = onPrimary, primaryContainer = selected, onPrimaryContainer = ink,
        secondary = primary, onSecondary = onPrimary, secondaryContainer = selected, onSecondaryContainer = ink,
        tertiary = primary, onTertiary = onPrimary, tertiaryContainer = selected, onTertiaryContainer = ink,
        background = Color(0xFFF5F5F7), onBackground = ink,
        surface = surface, onSurface = ink, surfaceVariant = DeversPalette.lightRaised,
        onSurfaceVariant = Color(0xFF555560), outline = Color(0xFF777780), outlineVariant = Color(0xFFD4D4DC),
        surfaceDim = Color(0xFFDEDEE4), surfaceBright = Color.White,
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF9F9FB),
        surfaceContainer = Color(0xFFF0F0F3), surfaceContainerHigh = DeversPalette.lightRaised,
        surfaceContainerHighest = Color(0xFFE1E1E6),
        inverseSurface = Color(0xFF29292F), inverseOnSurface = Color(0xFFF5F5F7), inversePrimary = accentColor(accent, true),
        error = Color(0xFFB3261E), onError = Color.White, errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002)
    )
    CompositionLocalProvider(LocalGlass provides glass) {
        MaterialTheme(colorScheme = colors, shapes = Shapes(
            small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(30.dp)
        )) {
            // MaterialTheme does not set LocalContentColor for arbitrary Box/Canvas content.
            CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
        }
    }
}

@Composable
internal fun DeversBackdrop(content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val glass = LocalGlass.current
    Box(Modifier.fillMaxSize().background(colors.background)) {
        if (glass) {
            // Blur only a static decorative background layer on Android 12+.
            // Older versions use radial gradients; no text or interactive content is blurred.
            val blur = if (Build.VERSION.SDK_INT >= 31) Modifier.blur(38.dp) else Modifier
            Box(Modifier.align(Alignment.TopEnd).offset(x = 75.dp, y = (-80).dp).size(350.dp)
                .then(blur).background(Brush.radialGradient(listOf(colors.secondaryContainer.copy(alpha = 0.29f), Color.Transparent)), CircleShape))
            Box(Modifier.align(Alignment.BottomStart).offset(x = (-90).dp, y = 55.dp).size(320.dp)
                .then(blur).background(Brush.radialGradient(listOf(colors.secondaryContainer.copy(alpha = 0.20f), Color.Transparent)), CircleShape))
        }
        CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
    }
}

@Composable
private fun glassColors(): CardColors = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = if (LocalGlass.current) 0.76f else 1f),
    contentColor = MaterialTheme.colorScheme.onSurface
)

@Composable
private fun glassBorder(): BorderStroke = BorderStroke(1.dp, Brush.linearGradient(listOf(
    MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    MaterialTheme.colorScheme.outlineVariant
)))

@Composable
internal fun GlassCard(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(24.dp),
                       content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = modifier, shape = shape, colors = glassColors(), border = glassBorder(), content = content)
}

@Composable
internal fun GlassCard(onClick: () -> Unit, modifier: Modifier = Modifier,
                       shape: Shape = RoundedCornerShape(24.dp), content: @Composable ColumnScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Card(onClick = onClick, modifier = modifier.pressMotion(interaction, 0.98f), shape = shape,
        colors = glassColors(), border = glassBorder(), interactionSource = interaction, content = content)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccentSwatches(value: String, onAccent: (String) -> Unit, accentLabel: String, defaultLabel: String) {
    val options = listOf("default", "#8B5CF6", "#2563EB", "#008577", "#D97706", "#E34F73", "#64748B")
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val selected = value.equals(option, ignoreCase = true)
            val label = if (option == "default") defaultLabel else "$accentLabel $option"
            MotionChip(selected = selected, onClick = { onAccent(option) },
                modifier = Modifier.semantics { contentDescription = label },
                label = {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(accentColor(option, dark))
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                })
        }
    }
}
