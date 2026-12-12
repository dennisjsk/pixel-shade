package dev.pixelshade.panel

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.text.font.FontWeight
import dev.pixelshade.media.MediaOutput
import dev.pixelshade.media.Media
import dev.pixelshade.media.MediaState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

private val CardShape = RoundedCornerShape(24.dp)
private val PeekWidth = 32.dp

@Composable
fun MediaCarousel(
    media: Media,
    sessions: List<MediaState>,
    onOpen: (MediaState) -> Unit,
    onOutput: (MediaState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState { sessions.size }
    HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(end = if (sessions.size > 1) PeekWidth else 0.dp),
        pageSpacing = 8.dp,
        key = { sessions[it].controller.sessionToken },
        modifier = modifier.fillMaxWidth().height(PanelDimens.mediaCard),
    ) { page ->
        sessions.getOrNull(page)?.let { MediaCard(media, it, onOpen, onOutput) }
    }
}

@Composable
private fun MediaCard(media: Media, state: MediaState, onOpen: (MediaState) -> Unit, onOutput: (MediaState) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val hasArt = state.art != null
    val contentColor = if (hasArt) Color.White else colors.onSurface
    Box(
        Modifier
            .fillMaxSize()
            .clip(CardShape)
            .background(colors.surfaceContainerHigh)
            .clickable { onOpen(state) },
    ) {
        state.art?.let { art ->
            Image(
                bitmap = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { renderEffect = BlurEffect(16.dp.toPx(), 16.dp.toPx(), TileMode.Clamp) },
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
        }
        Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                state.appIcon?.let {
                    Image(it, contentDescription = null, colorFilter = ColorFilter.tint(contentColor), modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.weight(1f))
                OutputChip(state.output, contentColor) { onOutput(state) }
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        state.title,
                        color = contentColor,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    state.artist?.let {
                        Text(
                            it,
                            color = contentColor.copy(alpha = 0.8f),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                PlayButton(state.isPlaying, hasArt) { media.playPause(state) }
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { media.previous(state) }) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = contentColor)
                }
                SeekBar(media, state, contentColor, Modifier.weight(1f))
                IconButton(onClick = { media.next(state) }) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = contentColor)
                }
                state.customActions.forEach { action ->
                    IconButton(onClick = { media.runAction(state, action) }) {
                        action.icon?.let {
                            Image(it, contentDescription = action.name, colorFilter = ColorFilter.tint(contentColor), modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputChip(output: MediaOutput, color: Color, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(alpha = 0.15f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(output.icon, contentDescription = "Output device", tint = color, modifier = Modifier.size(18.dp))
        output.name?.let {
            Text(it, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun PlayButton(isPlaying: Boolean, hasArt: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val corner by animateDpAsState(if (isPlaying) 16.dp else 24.dp)
    Box(
        Modifier
            .size(width = 72.dp, height = 48.dp)
            .clip(RoundedCornerShape(corner))
            .background(if (hasArt) Color.White.copy(alpha = 0.9f) else colors.primaryContainer)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = if (isPlaying) "Pause" else "Play",
            tint = if (hasArt) Color.Black else colors.onPrimaryContainer,
        )
    }
}

@Composable
private fun SeekBar(media: Media, state: MediaState, color: Color, modifier: Modifier) {
    if (state.duration <= 0) {
        Spacer(modifier)
        return
    }
    val duration = state.duration.toFloat()
    var position by remember { mutableFloatStateOf(state.currentPosition().toFloat()) }
    var isSeeking by remember { mutableStateOf(false) }
    LaunchedEffect(state, isSeeking) {
        while (!isSeeking) {
            position = state.currentPosition().toFloat()
            if (!state.isPlaying) break
            delay(500)
        }
    }
    val isWaving = state.isPlaying && !isSeeking
    val amplitude by animateFloatAsState(if (isWaving) 1f else 0f, tween(400))
    val phase = remember { Animatable(0f) }
    LaunchedEffect(isWaving) {
        while (isWaving) phase.animateTo(phase.value + 1f, tween(WAVE_PERIOD_MILLIS, easing = LinearEasing))
    }
    fun seekFraction(x: Float, width: Int) = (x / width).coerceIn(0f, 1f) * duration
    Canvas(
        modifier
            .padding(horizontal = 8.dp)
            .height(32.dp)
            .pointerInput(duration) {
                detectTapGestures { media.seekTo(state, seekFraction(it.x, size.width).toLong()) }
            }
            .pointerInput(duration) {
                detectHorizontalDragGestures(
                    onDragStart = { isSeeking = true },
                    onDragEnd = {
                        media.seekTo(state, position.toLong())
                        isSeeking = false
                    },
                    onDragCancel = { isSeeking = false },
                ) { change, _ -> position = seekFraction(change.position.x, size.width) }
            },
    ) {
        val progressX = size.width * (position / duration).coerceIn(0f, 1f)
        val centerY = size.height / 2
        val stroke = 3.dp.toPx()
        val waveLength = 20.dp.toPx()
        val waveHeight = 3.dp.toPx() * amplitude
        val gap = 6.dp.toPx()
        val wave = Path().apply {
            moveTo(0f, centerY)
            var x = 0f
            while (x < progressX) {
                lineTo(x, centerY + waveHeight * sin(2 * PI.toFloat() * (x / waveLength - phase.value)))
                x += 2f
            }
            lineTo(progressX, centerY + waveHeight * sin(2 * PI.toFloat() * (progressX / waveLength - phase.value)))
        }
        drawPath(wave, color, style = Stroke(stroke, cap = StrokeCap.Round))
        if (progressX + gap < size.width) {
            drawLine(color.copy(alpha = 0.3f), Offset(progressX + gap, centerY), Offset(size.width, centerY), stroke, StrokeCap.Round)
        }
        drawRoundRect(
            color,
            topLeft = Offset(progressX - stroke / 2, centerY - 8.dp.toPx()),
            size = Size(stroke, 16.dp.toPx()),
            cornerRadius = CornerRadius(stroke / 2),
        )
    }
}

private const val WAVE_PERIOD_MILLIS = 1000
