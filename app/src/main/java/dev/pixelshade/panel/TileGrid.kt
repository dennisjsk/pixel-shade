package dev.pixelshade.panel

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.basicMarquee
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.pixelshade.tiles.Tile
import kotlin.math.abs

class TileActions(val onClick: (Tile) -> Unit, val onDetails: (Tile) -> Unit, val onLongClick: (Tile) -> Unit)


@Composable
private fun IconTile(tile: Tile, actions: TileActions, modifier: Modifier) {
    TileSurface(tile, actions, modifier) { contentColor ->
        TileIcon(tile, contentColor, Modifier.align(Alignment.Center))
    }
}

private fun packRows(tiles: List<Tile>, smallTileIds: Set<String>): List<List<Tile>> {
    val rows = mutableListOf<MutableList<Tile>>()
    var usedColumns = PanelDimens.COLUMNS
    tiles.forEach { tile ->
        val span = if (tile.id in smallTileIds) 1 else 2
        if (usedColumns + span > PanelDimens.COLUMNS) {
            rows += mutableListOf<Tile>()
            usedColumns = 0
        }
        rows.last() += tile
        usedColumns += span
    }
    return rows
}

@Composable
fun TilePager(
    tiles: List<Tile>,
    smallTileIds: Set<String>,
    actions: TileActions,
    isPagingEnabled: Boolean,
    expansion: () -> Float,
    footerModifier: Modifier,
    footerEnd: @Composable () -> Unit,
) {
    val pages = remember(tiles, smallTileIds) { packRows(tiles, smallTileIds).chunked(PanelDimens.ROWS) }
    val pagerState = rememberPagerState { pages.size }
    LaunchedEffect(isPagingEnabled) {
        if (!isPagingEnabled) pagerState.scrollToPage(0)
    }
    Column {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = isPagingEnabled,
            pageSpacing = 16.dp,
            verticalAlignment = Alignment.Top,
            modifier = Modifier.fillMaxWidth().height(PanelDimens.grid),
        ) { page ->
            BoxWithConstraints {
                val cell = (maxWidth - PanelDimens.gap * (PanelDimens.COLUMNS - 1)) / PanelDimens.COLUMNS
                Column(verticalArrangement = Arrangement.spacedBy(PanelDimens.gap)) {
                    pages[page].forEachIndexed { rowIndex, row ->
                        val revealsOnExpand = page == 0 && rowIndex >= PanelDimens.COLLAPSED_ROWS
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(PanelDimens.gap),
                            modifier = Modifier.graphicsLayer { if (revealsOnExpand) alpha = expansion() },
                        ) {
                            row.forEach { tile ->
                                if (tile.id in smallTileIds) {
                                    IconTile(tile, actions, Modifier.width(cell).height(PanelDimens.largeTile))
                                } else {
                                    LargeTile(tile, actions, Modifier.width(cell * 2 + PanelDimens.gap))
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(footerModifier.fillMaxWidth().height(PanelDimens.gridFooter), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            PageIndicator(pages.size) { pagerState.currentPage + pagerState.currentPageOffsetFraction }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { footerEnd() }
        }
    }
}

@Composable
private fun LargeTile(tile: Tile, actions: TileActions, modifier: Modifier) {
    val state by tile.state.collectAsState()
    val isSplit = tile.hasDetails
    TileSurface(tile, actions, modifier.height(PanelDimens.largeTile), isSplit) { contentColor ->
        Row(
            Modifier.align(Alignment.CenterStart).padding(start = if (isSplit) 12.dp else 20.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isSplit) SplitTileIcon(tile, state.isOn, actions) else TileIcon(tile, contentColor)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    tile.label,
                    color = contentColor,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                state.secondaryLabel?.let {
                    Text(
                        it,
                        color = contentColor.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(),
                    )
                }
            }
        }
    }
}

@Composable
fun TileIcon(tile: Tile, tint: Color, modifier: Modifier = Modifier) {
    val bitmap = tile.bitmapIcon
    if (bitmap == null) {
        val icon = tile.state.collectAsState().value.icon ?: tile.icon
        Icon(icon, contentDescription = tile.label, tint = tint, modifier = modifier)
    } else {
        Image(
            bitmap = bitmap.image,
            contentDescription = tile.label,
            colorFilter = if (bitmap.isMonochrome) ColorFilter.tint(tint) else null,
            modifier = modifier.size(24.dp),
        )
    }
}

@Composable
private fun SplitTileIcon(tile: Tile, isOn: Boolean, actions: TileActions) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(if (isOn) colors.primary else colors.surfaceContainerHighest)
    val tint by animateColorAsState(if (isOn) colors.onPrimary else colors.onSurface)
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(background)
            .combinedClickable(onClick = { actions.onClick(tile) }, onLongClick = { actions.onLongClick(tile) }),
        contentAlignment = Alignment.Center,
    ) {
        TileIcon(tile, tint)
    }
}

@Composable
private fun TileSurface(
    tile: Tile,
    actions: TileActions,
    modifier: Modifier,
    isSplit: Boolean = false,
    content: @Composable BoxScope.(Color) -> Unit,
) {
    val state by tile.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    val isFilled = state.isOn && !isSplit
    val background by animateColorAsState(if (isFilled) colors.primary else colors.surfaceContainerHigh)
    val contentColor by animateColorAsState(if (isFilled) colors.onPrimary else colors.onSurface)
    val cornerRadius by animateDpAsState(if (state.isOn) 20.dp else PanelDimens.largeTile / 2)
    Box(
        modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(background)
            .combinedClickable(
                onClick = { if (isSplit) actions.onDetails(tile) else actions.onClick(tile) },
                onLongClick = { actions.onLongClick(tile) },
            ),
    ) {
        content(contentColor)
    }
}

@Composable
private fun PageIndicator(pageCount: Int, position: () -> Float) {
    if (pageCount < 2) return
    val active = MaterialTheme.colorScheme.onSurfaceVariant
    val inactive = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.size(6.dp * pageCount + 6.dp * (pageCount - 1) + 10.dp, 6.dp)) {
        val dot = size.height
        val extra = 10.dp.toPx()
        var x = 0f
        repeat(pageCount) { page ->
            val fraction = (1 - abs(page - position())).coerceIn(0f, 1f)
            val width = dot + extra * fraction
            drawRoundRect(lerp(inactive, active, fraction), Offset(x, 0f), Size(width, dot), CornerRadius(dot / 2))
            x += width + dot
        }
    }
}
