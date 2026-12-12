package dev.pixelshade.tiles

import android.content.Intent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.flow.StateFlow

data class TileState(
    val isOn: Boolean = false,
    val secondaryLabel: String? = null,
    val clickIntent: Intent? = null,
    val icon: ImageVector? = null,
)

class TileBitmap(val image: ImageBitmap, val isMonochrome: Boolean)

fun onOffState(isOn: Boolean) = TileState(isOn, if (isOn) "On" else "Off")

fun needsPermissionState(isOn: Boolean, clickIntent: Intent) = TileState(isOn, "Tap to allow", clickIntent)

interface Tile {
    val id: String
    val label: String
    val icon: ImageVector
    val bitmapIcon: TileBitmap? get() = null
    val state: StateFlow<TileState>
    fun toggle()
    fun refresh() {}
    val closesPanel: Boolean get() = false
    val hasDetails: Boolean get() = false
    val detailsIntent: Intent? get() = settingsIntent
    val settingsIntent: Intent?
}
