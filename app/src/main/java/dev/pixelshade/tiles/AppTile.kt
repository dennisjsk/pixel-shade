package dev.pixelshade.tiles

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.service.quicksettings.TileService
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class AppTile(context: Context, val packageName: String) : Tile {
    private val packageManager = context.packageManager

    override val id = ID_PREFIX + packageName
    override val label = runCatching {
        packageManager.getApplicationInfo(packageName, 0).loadLabel(packageManager).toString()
    }.getOrDefault(packageName)
    override val icon = Icons.Rounded.Apps
    override val bitmapIcon = loadIcon()
    override val settingsIntent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null),
    )
    override val state: StateFlow<TileState> =
        MutableStateFlow(TileState(clickIntent = packageManager.getLaunchIntentForPackage(packageName)))

    override fun toggle() {}

    private fun loadIcon(): TileBitmap? {
        val tileService = packageManager
            .queryIntentServices(Intent(TileService.ACTION_QS_TILE).setPackage(packageName), 0)
            .firstOrNull { it.serviceInfo.icon != 0 }
            ?.serviceInfo
        if (tileService != null) {
            return TileBitmap(tileService.loadIcon(packageManager).toBitmap(ICON_SIZE, ICON_SIZE).asImageBitmap(), isMonochrome = true)
        }
        val appIcon = runCatching { packageManager.getApplicationIcon(packageName) }.getOrNull() ?: return null
        return TileBitmap(appIcon.toBitmap(ICON_SIZE, ICON_SIZE).asImageBitmap(), isMonochrome = false)
    }

    companion object {
        const val ID_PREFIX = "app:"
        private const val ICON_SIZE = 96
    }
}
