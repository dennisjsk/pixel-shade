package dev.pixelshade

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.PowerManager
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.graphics.asImageBitmap
import dev.pixelshade.notifications.Notifications
import dev.pixelshade.panel.PanelWindow
import dev.pixelshade.shizuku.Shell
import dev.pixelshade.panel.statusBarHeight
import dev.pixelshade.tiles.Caffeine
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

const val TAG = "PixelShade"
private const val SYSTEM_UI = "com.android.systemui"
private const val SHADE_CLASS = "android.widget.FrameLayout"
private const val SHADE_PANE_TITLE = "Notification shade."
private const val LOCK_SCREEN_PANE_TITLE = "Lock screen"
private const val LOCK_SCREEN_SHADE_RETRIES = 50

class ShadeService : AccessibilityService() {
    private lateinit var windowManager: WindowManager
    private lateinit var panel: PanelWindow
    private lateinit var strip: View
    private var isStripShown = false
    private var lockScreenShadeJob: Job? = null
    private val scope = MainScope()
    private lateinit var settings: PanelSettings
    private lateinit var settingsListener: SharedPreferences.OnSharedPreferenceChangeListener

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                panel.hide()
                Caffeine.stop()
            }
            updateStripVisibility()
        }
    }

    override fun onServiceConnected() {
        Log.d(TAG, "service connected")
        windowManager = getSystemService(WindowManager::class.java)
        Shell.init(this)
        panel = PanelWindow(this)
        settings = PanelSettings(this)
        settingsListener = settings.onChange(::updateStripVisibility)
        strip = View(this).apply { setOnTouchListener(StripDragListener()) }
        registerReceiver(
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            RECEIVER_NOT_EXPORTED,
        )
        updateStripVisibility()
        scope.launch {
            Caffeine.isActive.collect { if (isStripShown) windowManager.updateViewLayout(strip, stripLayoutParams()) }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (isStripShown) windowManager.updateViewLayout(strip, stripLayoutParams())
    }

    override fun onDestroy() {
        scope.cancel()
        settings.stopObserving(settingsListener)
        unregisterReceiver(screenReceiver)
        panel.hide()
        hideStrip()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        updateStripVisibility()
        if (event.isShadePane(LOCK_SCREEN_PANE_TITLE)) lockScreenShadeJob?.cancel()
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (settings.blocksLockScreenShade && event.isShadePane(SHADE_PANE_TITLE) &&
            keyguard.isKeyguardLocked && lockScreenShadeJob?.isActive != true
        ) {
            Log.d(TAG, "closing lock screen shade")
            lockScreenShadeJob = scope.launch {
                repeat(LOCK_SCREEN_SHADE_RETRIES) {
                    if (!keyguard.isKeyguardLocked) return@launch
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    delay(100)
                }
            }
        }
        if (isStripShown && event.packageName == SYSTEM_UI && event.className == SHADE_CLASS &&
            event.contentChangeTypes == 0 && event.text.size > 1 && !event.isHeadsUp()
        ) {
            Log.d(TAG, "replacing system shade: ${event.text}")
            replaceSystemShade()
        }
    }

    private fun AccessibilityEvent.isShadePane(title: String) =
        packageName == SYSTEM_UI && className == SHADE_CLASS && text.singleOrNull()?.toString() == title

    private fun AccessibilityEvent.isHeadsUp(): Boolean {
        val texts = text.map { it.toString() }.filter { it.isNotBlank() }.toSet()
        return Notifications.items.value.any { it.title in texts || it.text in texts }
    }

    private fun replaceSystemShade() {
        if (!panel.isShown) captureBackdrop(onDone = panel::open)
        performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
    }

    override fun onInterrupt() {}

    private fun captureBackdrop(onDone: () -> Unit = {}) {
        panel.releaseBackdrop()
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(screenshot: ScreenshotResult) {
                val buffer = screenshot.hardwareBuffer
                panel.backdrop = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)?.asImageBitmap()
                buffer.close()
                onDone()
            }

            override fun onFailure(errorCode: Int) {
                Log.d(TAG, "screenshot failed: $errorCode")
                onDone()
            }
        })
    }

    private fun updateStripVisibility() {
        val isUnlocked = getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (isUnlocked && settings.isEnabled) showStrip() else hideStrip()
    }

    private fun showStrip() {
        if (isStripShown) return
        val params = stripLayoutParams()
        windowManager.addView(strip, params)
        isStripShown = true
        Log.d(TAG, "strip shown, height ${params.height}")
    }

    private fun hideStrip() {
        if (!settings.isEnabled && panel.isShown) panel.hide()
        if (!isStripShown) return
        windowManager.removeView(strip)
        isStripShown = false
        Log.d(TAG, "strip hidden")
    }

    private fun stripLayoutParams(): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            statusBarHeight(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            if (Caffeine.isActive.value) flags = flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            gravity = Gravity.TOP
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    private inner class StripDragListener : View.OnTouchListener {
        private val touchSlop = ViewConfiguration.get(this@ShadeService).scaledTouchSlop
        private var startY = 0f
        private var isDragging = false
        private var isQuickPullDown = false
        private var velocityTracker: VelocityTracker? = null

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.rawY
                    isDragging = false
                    isQuickPullDown = PanelSettings(this@ShadeService).quickPullDown.matches(event.rawX, view.width)
                    captureBackdrop()
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                }
                MotionEvent.ACTION_MOVE -> {
                    velocityTracker?.addMovement(event)
                    if (!isDragging && event.rawY - startY > touchSlop) {
                        isDragging = true
                        panel.show()
                    }
                    if (isDragging) {
                        panel.dragTo(if (isQuickPullDown) event.rawY * panel.expandedHeight / panel.collapsedHeight else event.rawY)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    velocityTracker?.addMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000)
                    if (isDragging) panel.settle(velocityTracker?.yVelocity ?: 0f, isQuickPullDown) else panel.releaseBackdrop()
                    velocityTracker?.recycle()
                    velocityTracker = null
                    isDragging = false
                }
            }
            return true
        }
    }
}
