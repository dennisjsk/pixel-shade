package dev.pixelshade

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import dev.pixelshade.panel.TileIcon
import dev.pixelshade.tiles.AppTile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.pixelshade.tiles.Tile
import dev.pixelshade.tiles.TileLayout
import dev.pixelshade.tiles.allTiles
import kotlin.math.roundToInt

private val RowHeight = 64.dp
private val RowSpacing = 8.dp

@Composable
fun EditTiles(contentPadding: PaddingValues) {
    val context = LocalContext.current
    val layout = remember { TileLayout(context) }
    var visible by remember { mutableStateOf(layout.visible(allTiles(context))) }
    var hidden by remember { mutableStateOf(layout.hidden(allTiles(context))) }
    var isPickingApp by remember { mutableStateOf(false) }
    var smallTileIds by remember { mutableStateOf(layout.smallTileIds()) }

    fun update(newVisible: List<Tile>, newHidden: List<Tile>) {
        visible = newVisible
        hidden = newHidden
        layout.save(newVisible, newHidden)
    }

    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(16.dp),
    ) {
        SectionTitle("Active tiles · drag to reorder")
        ReorderableTiles(
            tiles = visible,
            onMove = { from, to ->
                update(visible.toMutableList().apply { add(to, removeAt(from)) }, hidden)
            },
            onRemove = { tile -> update(visible - tile, hidden + tile) },
            isSmall = { tile -> tile.id in smallTileIds },
            onToggleSize = { tile ->
                layout.setSmall(tile, tile.id !in smallTileIds)
                smallTileIds = layout.smallTileIds()
            },
        )
        Spacer(Modifier.height(24.dp))
        SectionTitle("Hidden tiles")
        if (hidden.isEmpty()) {
            Text(
                "All tiles are active.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(RowSpacing)) {
            hidden.forEach { tile ->
                TileRow(tile) {
                    if (tile is AppTile) {
                        IconButton(onClick = {
                            layout.removeApp(tile.packageName)
                            update(visible, hidden - tile)
                        }) {
                            Icon(Icons.Rounded.Delete, "Delete ${tile.label}")
                        }
                    }
                    IconButton(onClick = { update(visible + tile, hidden - tile) }) {
                        Icon(Icons.Rounded.AddCircle, "Add ${tile.label}", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        OutlinedButton(onClick = { isPickingApp = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Add app shortcut")
        }
    }

    if (isPickingApp) {
        AppPicker(
            onPick = { packageName ->
                isPickingApp = false
                layout.addApp(packageName)
                val tile = allTiles(context).first { it.id == AppTile.ID_PREFIX + packageName }
                if (tile !in visible) update(visible + tile, hidden - tile)
            },
            onDismiss = { isPickingApp = false },
        )
    }
}

@Composable
private fun ReorderableTiles(
    tiles: List<Tile>,
    onMove: (Int, Int) -> Unit,
    onRemove: (Tile) -> Unit,
    isSmall: (Tile) -> Boolean,
    onToggleSize: (Tile) -> Unit,
) {
    val rowHeightPx = with(LocalDensity.current) { (RowHeight + RowSpacing).toPx() }
    val currentTiles by rememberUpdatedState(tiles)
    val currentOnMove by rememberUpdatedState(onMove)
    var draggedId by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    Column(verticalArrangement = Arrangement.spacedBy(RowSpacing)) {
        tiles.forEach { tile ->
            key(tile.id) {
                val isDragged = tile.id == draggedId
                TileRow(
                    tile = tile,
                    modifier = Modifier
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer { translationY = if (isDragged) dragOffset else 0f }
                        .then(if (isDragged) Modifier.shadow(8.dp, RoundedCornerShape(16.dp)) else Modifier),
                ) {
                    TextButton(onClick = { onToggleSize(tile) }) {
                        Text(if (isSmall(tile)) "1×1" else "2×1")
                    }
                    IconButton(onClick = { onRemove(tile) }) {
                        Icon(Icons.Rounded.RemoveCircle, "Hide ${tile.label}", tint = MaterialTheme.colorScheme.error)
                    }
                    Icon(
                        Icons.Rounded.DragHandle,
                        contentDescription = "Drag ${tile.label}",
                        modifier = Modifier
                            .padding(12.dp)
                            .pointerInput(tile.id) {
                                detectDragGestures(
                                    onDragStart = {
                                        draggedId = tile.id
                                        dragOffset = 0f
                                    },
                                    onDragEnd = { draggedId = null },
                                    onDragCancel = { draggedId = null },
                                ) { change, amount ->
                                    change.consume()
                                    dragOffset += amount.y
                                    val from = currentTiles.indexOfFirst { it.id == tile.id }
                                    val to = (from + (dragOffset / rowHeightPx).roundToInt()).coerceIn(0, currentTiles.lastIndex)
                                    if (to != from) {
                                        currentOnMove(from, to)
                                        dragOffset -= (to - from) * rowHeightPx
                                    }
                                }
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun TileRow(tile: Tile, modifier: Modifier = Modifier, actions: @Composable () -> Unit) {
    Row(
        modifier
            .fillMaxWidth()
            .height(RowHeight)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TileIcon(tile, LocalContentColor.current)
        Spacer(Modifier.width(16.dp))
        Text(tile.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        actions()
    }
}

private class AppEntry(val packageName: String, val label: String, val icon: ImageBitmap)

@Composable
private fun AppPicker(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val apps by produceState<List<AppEntry>?>(null) {
        value = withContext(Dispatchers.IO) { launcherApps(context) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Choose an app") },
        text = {
            val loaded = apps
            if (loaded == null) {
                CircularProgressIndicator()
            } else {
                LazyColumn(Modifier.heightIn(max = 480.dp)) {
                    items(loaded, key = { it.packageName }) { app ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onPick(app.packageName) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(app.icon, contentDescription = null, modifier = Modifier.size(36.dp))
                            Spacer(Modifier.width(16.dp))
                            Text(app.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
    )
}

private fun launcherApps(context: Context): List<AppEntry> {
    val packageManager = context.packageManager
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return packageManager.queryIntentActivities(launcherIntent, 0)
        .distinctBy { it.activityInfo.packageName }
        .filter { it.activityInfo.packageName != context.packageName }
        .map {
            AppEntry(
                packageName = it.activityInfo.packageName,
                label = it.loadLabel(packageManager).toString(),
                icon = it.loadIcon(packageManager).toBitmap(96, 96).asImageBitmap(),
            )
        }
        .sortedBy { it.label.lowercase() }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}
