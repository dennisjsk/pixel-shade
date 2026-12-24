package dev.pixelshade.panel

import android.content.Intent
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.pixelshade.MainActivity
import dev.pixelshade.canWriteSettings
import dev.pixelshade.writeSettingsIntent
import kotlinx.coroutines.delay
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

object PanelDimens {
    const val COLUMNS = 4
    const val ROWS = 4
    const val COLLAPSED_ROWS = 2
    const val SCALE = 0.9f

    val statusTopPadding = 12.dp
    val header = 80.dp
    val brightness = 48.dp
    val largeTile = 72.dp
    val gap = 8.dp
    val sectionGap = 16.dp
    val gridFooter = 40.dp
    val mediaCard = 176.dp
    val bottomBar = 56.dp
    val collapsedTop = 8.dp
    val bottomPadding = 16.dp

    val grid = rowsHeight(ROWS)
    val brightnessBlock = brightness
    val collapsedContent = statusTopPadding + collapsedTop + rowsHeight(COLLAPSED_ROWS) + bottomPadding
    val expandedContent = statusTopPadding + header + sectionGap + grid + gridFooter + bottomPadding
    val mediaBlock = mediaCard + sectionGap

    fun expandedTop(showBrightness: Boolean) = header + sectionGap + if (showBrightness) brightnessBlock else 0.dp

    private fun rowsHeight(rows: Int) = largeTile * rows + gap * (rows - 1)
}

private val BACKDROP_BLUR = 32.dp
private const val BACKDROP_SCALE = 4f

@Composable
fun Panel(window: PanelWindow) {
    val colors = MaterialTheme.colorScheme
    val collapsedHeight = window.collapsedHeight
    val backdrop = window.backdrop
    val backgroundAlpha = if (backdrop != null) 0.45f else 0.92f
    val tileActions = remember { TileActions(window::clickTile, window::openTileDetails, window::longClickTile) }
    val listState = rememberLazyListState()
    val listFling = ScrollableDefaults.flingBehavior()
    var isListDrag by remember { mutableStateOf(false) }
    val isFullyExpanded by remember { derivedStateOf { window.expansion >= 1f } }
    val now = currentTime()

    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
        if (backdrop != null) {
            Image(
                bitmap = backdrop,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .wrapContentSize(Alignment.TopStart)
                    .fillMaxSize(1f / BACKDROP_SCALE)
                    .graphicsLayer {
                        alpha = window.backdropReveal
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = BACKDROP_SCALE
                        scaleY = BACKDROP_SCALE
                        val radius = BACKDROP_BLUR.toPx() / BACKDROP_SCALE
                        renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                    },
            )
        }
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind { drawRect(colors.surface.copy(alpha = backgroundAlpha * window.backgroundProgress)) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        if (offset.y > window.sheetHeight.value) window.close()
                    }
                }
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta ->
                        val rest = if (isListDrag && window.isCollapsed) delta + listState.dispatchRawDelta(-delta) else delta
                        if (rest != 0f) window.dragBy(rest)
                    },
                    onDragStarted = { offset ->
                        isListDrag = window.expansion == 0f && offset.y > window.sheetHeight.value
                    },
                    onDragStopped = { velocity ->
                        if (isListDrag && window.isCollapsed) {
                            listState.scroll { with(listFling) { performFling(-velocity) } }
                        } else {
                            window.settle(velocity)
                        }
                    },
                ),
        ) {
            if (!isFullyExpanded) {
                NotificationList(
                    window = window,
                    listState = listState,
                    now = now,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = with(LocalDensity.current) { collapsedHeight.toDp() })
                        .graphicsLayer {
                            translationY = window.sheetHeight.value - collapsedHeight
                            alpha = window.reveal * (1f - window.expansion)
                        }
                        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                        .background(colors.surface.copy(alpha = 0.4f)),
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .layout { measurable, constraints ->
                        val height = maxOf(window.sheetHeight.value, collapsedHeight).toInt()
                        val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                        layout(placeable.width, height) { placeable.place(0, 0) }
                    }
                    .graphicsLayer {
                        translationY = minOf(0f, window.sheetHeight.value - collapsedHeight)
                        alpha = window.reveal
                    }
                    .clipToBounds(),
            ) {
                PanelContent(window, tileActions)
                StatusRow(window)
            }
            if (window.expansion > 0f) {
                BottomBar(
                    window,
                    Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
                        .graphicsLayer { alpha = window.expansion },
                )
            }
        }
    }
}

@Composable
private fun PanelContent(window: PanelWindow, tileActions: TileActions) {
    val isFullyExpanded by remember { derivedStateOf { window.expansion >= 1f } }
    val isExpanding by remember { derivedStateOf { window.expansion > 0f } }
    val hasMedia by remember { derivedStateOf { window.media.sessions.value.isNotEmpty() } }
    val fadeWithExpansion = Modifier.graphicsLayer { alpha = window.expansion }

    Column(
        Modifier
            .fillMaxWidth()
            .wrapContentHeight(Alignment.Top, unbounded = true)
            .offset {
                val collapsedOffset = (PanelDimens.collapsedTop - PanelDimens.expandedTop(window.showsBrightness)).toPx()
                IntOffset(0, lerp(collapsedOffset, 0f, window.expansion).roundToInt())
            }
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(with(LocalDensity.current) { window.statusBarHeight.toDp() } + PanelDimens.statusTopPadding))
        Header(window, fadeWithExpansion)
        if (window.showsBrightness) {
            if (isExpanding) Brightness(window, fadeWithExpansion) else Spacer(Modifier.height(PanelDimens.brightness))
        }
        Spacer(Modifier.height(PanelDimens.sectionGap))
        TilePager(
            tiles = window.tiles,
            smallTileIds = window.smallTileIds,
            actions = tileActions,
            isPagingEnabled = isFullyExpanded,
            expansion = { window.expansion },
            footerModifier = fadeWithExpansion,
            footerEnd = {
                IconButton(onClick = {
                    window.openSettings(
                        Intent(window.context, MainActivity::class.java)
                            .putExtra(MainActivity.EXTRA_EDIT_TILES, true)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK),
                    )
                }) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit tiles")
                }
            },
        )
        Column(fadeWithExpansion) {
            if (hasMedia) {
                MediaCarousel(
                    media = window.media,
                    sessions = window.media.sessions.collectAsState().value,
                    onOpen = { state ->
                        window.context.packageManager.getLaunchIntentForPackage(state.packageName)
                            ?.let(window::openSettings)
                    },
                    onOutput = { state ->
                        window.hide()
                        window.media.showOutputSwitcher(state)
                    },
                )
                Spacer(Modifier.height(PanelDimens.sectionGap))
            }
        }
    }
}

@Composable
private fun StatusRow(window: PanelWindow) {
    val now = currentTime()
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = PanelDimens.statusTopPadding)
            .height(with(LocalDensity.current) { window.statusBarHeight.toDp() })
            .padding(horizontal = 24.dp)
            .graphicsLayer { alpha = 1f - window.expansion },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(DateFormat.getTimeFormat(context).format(now), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(12.dp))
        Text(formatDate(now), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.weight(1f))
        StatusIcons(window.status)
    }
}

@Composable
private fun Header(window: PanelWindow, modifier: Modifier) {
    val now = currentTime()
    val context = LocalContext.current
    val carrier = window.status.state.collectAsState().value.carrier
    Column(modifier.height(PanelDimens.header), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(DateFormat.getTimeFormat(context).format(now), style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.weight(1f))
            Text(carrier, style = MaterialTheme.typography.labelLarge)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                formatDate(now),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.weight(1f))
            StatusIcons(window.status)
        }
    }
}

@Composable
private fun Brightness(window: PanelWindow, modifier: Modifier) {
    val brightness by window.brightness.value.collectAsState()
    val isAuto by window.brightness.isAuto.collectAsState()
    fun withWritePermission(action: () -> Unit) {
        if (window.context.canWriteSettings()) action() else window.openSettings(window.context.writeSettingsIntent())
    }
    BrightnessRow(
        value = brightness,
        isAuto = isAuto,
        onValueChange = { value -> withWritePermission { window.brightness.set(value) } },
        onAutoChange = { auto -> withWritePermission { window.brightness.setAuto(auto) } },
        modifier = modifier,
    )
}

@Composable
private fun BottomBar(window: PanelWindow, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().height(PanelDimens.bottomBar),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = { window.openSettings(Intent(Settings.ACTION_SETTINGS)) },
            colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            Icon(Icons.Outlined.Settings, contentDescription = "Settings")
        }
        FilledIconButton(onClick = window::openPowerMenu) {
            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "Power menu")
        }
    }
}

@Composable
internal fun currentTime(): Date {
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    return now
}

private fun formatDate(date: Date): String {
    val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEMMMd")
    return DateFormat.format(pattern, date).toString()
}
