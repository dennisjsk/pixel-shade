package dev.pixelshade.panel

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.BrightnessMedium
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

private val TrackHeight = 44.dp
private val OuterCorner = 20.dp
private val ThumbWidth = 4.dp
private val ThumbGap = 6.dp
private val InnerCorner = 4.dp
private val MinActiveWidth = 48.dp
private val MinSnap = 24.dp
private val IconSize = 24.dp
private val IconPadding = 12.dp

@Composable
fun BrightnessRow(
    value: Float,
    isAuto: Boolean,
    onValueChange: (Float) -> Unit,
    onAutoChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.height(PanelDimens.brightness), verticalAlignment = Alignment.CenterVertically) {
        BrightnessSlider(value, onValueChange, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        AutoBrightnessButton(isAuto, onAutoChange)
    }
}

@Composable
private fun BrightnessSlider(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier) {
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val colors = MaterialTheme.colorScheme
    val icon = rememberVectorPainter(Icons.Outlined.BrightnessMedium)
    Box(
        modifier
            .fillMaxWidth()
            .height(PanelDimens.brightness)
            .pointerInput(Unit) {
                detectTapGestures { currentOnValueChange(sliderValueAt(it.x)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ -> currentOnValueChange(sliderValueAt(change.position.x)) }
            }
            .drawBehind {
                val thumbX = drawSlider(value, colors.primary, colors.surfaceContainerHighest, colors.primary)
                val iconSize = IconSize.toPx()
                val iconLeft = size.width - IconPadding.toPx() - iconSize
                val tint = if (thumbX > iconLeft) colors.onPrimary else colors.onSurface
                translate(iconLeft, (size.height - iconSize) / 2) {
                    with(icon) { draw(Size(iconSize, iconSize), colorFilter = ColorFilter.tint(tint)) }
                }
            },
    )
}

@Composable
private fun AutoBrightnessButton(isAuto: Boolean, onAutoChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(if (isAuto) colors.primary else colors.surfaceContainerHighest)
    val tint by animateColorAsState(if (isAuto) colors.onPrimary else colors.onSurface)
    Box(
        Modifier
            .size(PanelDimens.brightness)
            .clip(CircleShape)
            .background(background)
            .clickable { onAutoChange(!isAuto) },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.BrightnessAuto, contentDescription = "Adaptive brightness", tint = tint)
    }
}

private fun DrawScope.drawSlider(value: Float, activeColor: Color, inactiveColor: Color, thumbColor: Color): Float {
    val thumbX = thumbRange(size.width).let { lerp(it.start, it.endInclusive, value) }
    val trackTop = (size.height - TrackHeight.toPx()) / 2
    val trackBottom = trackTop + TrackHeight.toPx()
    val outer = CornerRadius(OuterCorner.toPx())
    val inner = CornerRadius(InnerCorner.toPx())
    val halfThumb = ThumbWidth.toPx() / 2
    val gap = ThumbGap.toPx()

    val activeEnd = thumbX - halfThumb - gap
    drawPath(
        Path().apply {
            addRoundRect(RoundRect(0f, trackTop, activeEnd, trackBottom, outer, inner, inner, outer))
        },
        activeColor,
    )
    val inactiveStart = thumbX + halfThumb + gap
    if (inactiveStart < size.width) {
        drawPath(
            Path().apply {
                addRoundRect(RoundRect(inactiveStart, trackTop, size.width, trackBottom, inner, outer, outer, inner))
            },
            inactiveColor,
        )
    }
    drawRoundRect(
        thumbColor,
        topLeft = Offset(thumbX - halfThumb, 0f),
        size = Size(ThumbWidth.toPx(), size.height),
        cornerRadius = CornerRadius(halfThumb),
    )
    return thumbX
}

private fun Density.thumbRange(width: Float): ClosedFloatingPointRange<Float> {
    val start = MinActiveWidth.toPx() + ThumbGap.toPx() + ThumbWidth.toPx() / 2
    return start..(width - ThumbWidth.toPx() / 2)
}

private fun PointerInputScope.sliderValueAt(x: Float): Float {
    val range = thumbRange(size.width.toFloat())
    if (x - range.start < MinSnap.toPx()) return 0f
    return ((x - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
}
