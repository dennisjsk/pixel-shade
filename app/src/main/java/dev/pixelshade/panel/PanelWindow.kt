package dev.pixelshade.panel

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.pixelshade.PanelSettings
import dev.pixelshade.PixelShadeTheme
import dev.pixelshade.media.Media
import dev.pixelshade.tiles.Brightness
import dev.pixelshade.tiles.Listeners
import dev.pixelshade.tiles.Tile
import dev.pixelshade.tiles.TileLayout
import dev.pixelshade.tiles.allTiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs

@OptIn(ExperimentalComposeUiApi::class)
class PanelWindow(val context: Context) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val scope = CoroutineScope(AndroidUiDispatcher.Main)
    private val backCallback = OnBackInvokedCallback { close() }
    private var view: ComposeView? = null
    private var owner: OverlayOwner? = null

    val sheetHeight = Animatable(0f)
    private val tileLayout = TileLayout(context)
    var tiles by mutableStateOf(tileLayout.visible(allTiles(context)))
        private set
    var smallTileIds by mutableStateOf(tileLayout.smallTileIds())
        private set
    val brightness = Brightness(context)
    val media = Media(context)
    val status = SystemStatus(context)
    private val settings = PanelSettings(context)

    var showsBrightness by mutableStateOf(true)
        private set

    var statusBarHeight = 0f
        private set
    var collapsedHeight = 1f
        private set
    var expandedHeight = 2f
        private set
    var backdrop by mutableStateOf<ImageBitmap?>(null)

    private var isOpening by mutableStateOf(false)

    val isShown: Boolean
        get() = view != null

    val reveal: Float
        get() = (sheetHeight.value / collapsedHeight).coerceIn(0f, 1f)

    val backdropReveal: Float
        get() = if (isOpening) 1f else reveal

    val expansion: Float
        get() = ((sheetHeight.value - collapsedHeight) / (expandedHeight - collapsedHeight)).coerceIn(0f, 1f)

    val isCollapsed: Boolean
        get() = abs(sheetHeight.value - collapsedHeight) < 0.5f

    val backgroundProgress: Float
        get() = 0.7f * backdropReveal + 0.3f * expansion

    init {
        ComposeUiFlags.isAdaptiveRefreshRateEnabled = false
        scope.launch {
            media.sessions.map { it.isNotEmpty() }.distinctUntilChanged().collect {
                if (!isShown) return@collect
                val wasExpanded = abs(sheetHeight.value - expandedHeight) < 1f
                val wasCollapsed = abs(sheetHeight.value - collapsedHeight) < 1f
                measure()
                if (wasExpanded) sheetHeight.snapTo(expandedHeight)
                if (wasCollapsed) sheetHeight.snapTo(collapsedHeight)
            }
        }
    }

    fun show() {
        if (isShown) return
        measure()
        tiles = tileLayout.visible(allTiles(context))
        smallTileIds = tileLayout.smallTileIds()
        Listeners.start()
        tiles.forEach { it.refresh() }
        brightness.refresh()
        media.refresh()
        status.refresh()
        val newOwner = OverlayOwner()
        val newView = ComposeView(context).apply {
            setViewTreeLifecycleOwner(newOwner)
            setViewTreeSavedStateRegistryOwner(newOwner)
            setViewTreeViewModelStoreOwner(newOwner)
            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    v.findOnBackInvokedDispatcher()
                        ?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback)
                }

                override fun onViewDetachedFromWindow(v: View) {
                    v.findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(backCallback)
                }
            })
            setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density * PanelDimens.SCALE, density.fontScale)) {
                    PixelShadeTheme { Panel(this@PanelWindow) }
                }
            }
        }
        scope.launch { sheetHeight.snapTo(0f) }
        windowManager.addView(newView, layoutParams())
        view = newView
        owner = newOwner
    }

    fun open() {
        if (isShown) return
        show()
        isOpening = true
        scope.launch {
            try {
                sheetHeight.animateTo(collapsedHeight, spring(stiffness = 500f))
            } finally {
                isOpening = false
                dismissSystemShade()
            }
        }
    }

    fun hide() {
        isOpening = false
        view?.let { windowManager.removeView(it) }
        owner?.destroy()
        view = null
        owner = null
        releaseBackdrop()
        Listeners.stop()
    }

    fun releaseBackdrop() {
        backdrop?.asAndroidBitmap()?.recycle()
        backdrop = null
    }

    fun dragTo(height: Float) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { sheetHeight.snapTo(height.coerceIn(0f, expandedHeight)) }
    }

    fun dragBy(delta: Float) = dragTo(sheetHeight.value + delta)

    fun settle(velocity: Float, skipCollapsed: Boolean = false) {
        val height = sheetHeight.value
        val stops = if (skipCollapsed) listOf(0f, expandedHeight) else listOf(0f, collapsedHeight, expandedHeight)
        val target = when {
            velocity > FLING_VELOCITY -> stops.firstOrNull { it > height } ?: expandedHeight
            velocity < -FLING_VELOCITY -> stops.lastOrNull { it < height } ?: 0f
            else -> stops.minBy { abs(it - height) }
        }
        if (target == 0f) close() else animateTo(target)
    }

    fun close() {
        scope.launch {
            sheetHeight.animateTo(0f, spring(stiffness = 800f))
            hide()
            dismissSystemShade()
        }
    }

    fun clickTile(tile: Tile) {
        val clickIntent = tile.state.value.clickIntent
        if (clickIntent != null) return openSettings(clickIntent)
        tile.toggle()
        if (tile.closesPanel) close()
    }

    fun openTileDetails(tile: Tile) {
        val intent = tile.detailsIntent ?: return clickTile(tile)
        openSettings(intent)
    }

    fun longClickTile(tile: Tile) {
        tile.settingsIntent?.let(::openSettings)
    }

    fun openPowerMenu() {
        hide()
        (context as AccessibilityService).performGlobalAction(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)
    }

    fun openSettings(intent: Intent) {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        close()
    }

    private fun dismissSystemShade() {
        (context as AccessibilityService).performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
    }

    private fun measure() {
        val mediaBlock = if (media.sessions.value.isNotEmpty()) PanelDimens.mediaBlock else 0.dp
        statusBarHeight = context.statusBarHeight().toFloat()
        collapsedHeight = statusBarHeight + PanelDimens.collapsedContent.toPx()
        showsBrightness = settings.showBrightness
        val brightnessBlock = if (showsBrightness) PanelDimens.brightnessBlock else 0.dp
        expandedHeight = statusBarHeight + (PanelDimens.expandedContent + brightnessBlock + mediaBlock).toPx()
    }

    private fun animateTo(target: Float) {
        scope.launch { sheetHeight.animateTo(target, spring(stiffness = 500f)) }
    }

    private fun Dp.toPx() = value * context.resources.displayMetrics.density * PanelDimens.SCALE

    private fun layoutParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        fitInsetsTypes = 0
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }

    private companion object {
        const val FLING_VELOCITY = 1000f
    }
}

fun Context.statusBarHeight(): Int = getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
    .getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top

private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry get() = savedStateController.savedStateRegistry
    override val viewModelStore = ViewModelStore()

    init {
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}
