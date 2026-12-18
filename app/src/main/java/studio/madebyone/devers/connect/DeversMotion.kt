package studio.madebyone.devers.connect

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

// Keep Material's ripple, semantics, minimum touch targets and interaction source.
// Only the visual layer scales; no extra click handler or duplicate requests.
@Composable
internal fun Modifier.pressMotion(source: MutableInteractionSource, pressedScale: Float = 0.96f): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) pressedScale else 1f,
        animationSpec = tween(if (pressed) 85 else 165), label = "press scale")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
internal fun MotionButton(onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    Button(onClick = onClick, modifier = modifier.pressMotion(source), enabled = enabled,
        interactionSource = source, content = content)
}

@Composable
internal fun MotionOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    OutlinedButton(onClick = onClick, modifier = modifier.pressMotion(source), enabled = enabled,
        interactionSource = source, content = content)
}

@Composable
internal fun MotionTextButton(onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    TextButton(onClick = onClick, modifier = modifier.pressMotion(source), enabled = enabled,
        interactionSource = source, content = content)
}

@Composable
internal fun MotionIconButton(onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    IconButton(onClick = onClick, modifier = modifier.pressMotion(source, 0.90f), enabled = enabled,
        interactionSource = source, content = content)
}

@Composable
internal fun MotionChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit,
    modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    FilterChip(selected = selected, onClick = onClick, label = label,
        modifier = modifier.pressMotion(source), interactionSource = source)
}

@Composable
internal fun MotionSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    Switch(checked = checked, onCheckedChange = onCheckedChange,
        modifier = modifier.pressMotion(source, 0.97f), interactionSource = source)
}

@Composable
internal fun MotionProgress(progress: Float, modifier: Modifier = Modifier) {
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(260), label = "operation progress")
    LinearProgressIndicator(progress = { animated }, modifier = modifier)
}
