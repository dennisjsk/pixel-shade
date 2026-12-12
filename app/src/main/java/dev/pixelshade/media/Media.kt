package dev.pixelshade.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.graphics.drawable.toBitmap
import dev.pixelshade.hasNotificationAccess
import dev.pixelshade.notifications.Notifications
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class MediaAction(val name: String, val icon: ImageBitmap?, val action: PlaybackState.CustomAction)

data class MediaOutput(val name: String?, val icon: ImageVector)

data class MediaState(
    val controller: MediaController,
    val title: String,
    val artist: String?,
    val art: ImageBitmap?,
    val appIcon: ImageBitmap?,
    val isPlaying: Boolean,
    val position: Long,
    val positionUpdateTime: Long,
    val speed: Float,
    val duration: Long,
    val customActions: List<MediaAction>,
    val output: MediaOutput,
) {
    val packageName: String get() = controller.packageName

    fun currentPosition(): Long {
        if (!isPlaying) return position
        val elapsed = (SystemClock.elapsedRealtime() - positionUpdateTime) * speed
        return (position + elapsed.toLong()).coerceIn(0, duration.coerceAtLeast(0))
    }
}

class Media(private val context: Context) {
    private val sessionManager = context.getSystemService(MediaSessionManager::class.java)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val listenerComponent = ComponentName(context, MediaListener::class.java)
    private val mutableSessions = MutableStateFlow<List<MediaState>>(emptyList())
    val sessions: StateFlow<List<MediaState>> = mutableSessions

    private var controllers = emptyList<MediaController>()
    private val actionIcons = mutableMapOf<Pair<String, Int>, ImageBitmap?>()
    private val appIcons = mutableMapOf<String, ImageBitmap>()
    private var isListening = false

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = update()
        override fun onMetadataChanged(metadata: MediaMetadata?) = update()
        override fun onSessionDestroyed() = select(sessionManager.getActiveSessions(listenerComponent))
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        select(controllers.orEmpty())
    }

    fun refresh() {
        if (!context.hasNotificationAccess()) return
        if (!isListening) {
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent)
            isListening = true
        }
        select(sessionManager.getActiveSessions(listenerComponent))
    }

    fun playPause(state: MediaState) {
        val controls = state.controller.transportControls
        if (state.isPlaying) controls.pause() else controls.play()
    }

    fun next(state: MediaState) = state.controller.transportControls.skipToNext()

    fun previous(state: MediaState) = state.controller.transportControls.skipToPrevious()

    fun seekTo(state: MediaState, position: Long) = state.controller.transportControls.seekTo(position)

    fun runAction(state: MediaState, action: MediaAction) =
        state.controller.transportControls.sendCustomAction(action.action, null)

    fun showOutputSwitcher(state: MediaState) {
        context.sendBroadcast(
            Intent(ACTION_LAUNCH_MEDIA_OUTPUT).setPackage(SYSTEM_UI).putExtra(EXTRA_PACKAGE_NAME, state.packageName),
        )
    }

    private fun select(newControllers: List<MediaController>) {
        val oldTokens = controllers.map { it.sessionToken }.toSet()
        val newTokens = newControllers.map { it.sessionToken }.toSet()
        controllers.filter { it.sessionToken !in newTokens }.forEach { it.unregisterCallback(controllerCallback) }
        newControllers.filter { it.sessionToken !in oldTokens }.forEach { it.registerCallback(controllerCallback) }
        controllers = newControllers
        update()
    }

    private fun update() {
        val output = localOutput()
        mutableSessions.value = controllers.mapNotNull { stateOf(it, output) }
    }

    private fun stateOf(controller: MediaController, localOutput: MediaOutput): MediaState? {
        val metadata = controller.metadata ?: return null
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE) ?: return null
        val playback = controller.playbackState
        val packageName = controller.packageName
        val isRemote = controller.playbackInfo.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
        return MediaState(
            controller = controller,
            title = title,
            artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST),
            art = artOf(metadata)?.asImageBitmap(),
            appIcon = appIcons[packageName] ?: Notifications.mediaIcon(packageName)?.also { appIcons[packageName] = it },
            isPlaying = playback?.state == PlaybackState.STATE_PLAYING,
            position = playback?.position ?: 0,
            positionUpdateTime = playback?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime(),
            speed = playback?.playbackSpeed ?: 1f,
            duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION),
            customActions = playback?.customActions.orEmpty().take(MAX_CUSTOM_ACTIONS).map { action ->
                MediaAction(action.name.toString(), actionIcon(packageName, action.icon), action)
            },
            output = if (isRemote) MediaOutput(null, Icons.Rounded.Cast) else localOutput,
        )
    }

    private fun actionIcon(packageName: String, resId: Int) = actionIcons.getOrPut(packageName to resId) {
        runCatching {
            context.packageManager.getResourcesForApplication(packageName)
                .getDrawable(resId, null).toBitmap(ACTION_ICON_SIZE, ACTION_ICON_SIZE).asImageBitmap()
        }.getOrNull()
    }

    private fun localOutput(): MediaOutput {
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
        val device = runCatching { audioManager.getAudioDevicesForAttributes(attributes).firstOrNull() }.getOrNull()
        val name = device?.productName?.toString()
        return when (device?.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET -> MediaOutput(name, Icons.Rounded.Headphones)
            AudioDeviceInfo.TYPE_BLE_SPEAKER -> MediaOutput(name, Icons.Rounded.Speaker)
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET ->
                MediaOutput(name, Icons.Rounded.Headset)
            else -> MediaOutput(null, Icons.Rounded.PhoneAndroid)
        }
    }

    private fun artOf(metadata: MediaMetadata): Bitmap? =
        metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

    private companion object {
        const val MAX_CUSTOM_ACTIONS = 2
        const val ACTION_ICON_SIZE = 72
        const val SYSTEM_UI = "com.android.systemui"
        const val ACTION_LAUNCH_MEDIA_OUTPUT = "com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG"
        const val EXTRA_PACKAGE_NAME = "package_name"
    }
}
