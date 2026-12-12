package dev.pixelshade.notifications

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.RemoteViews
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class NotificationMessage(val sender: String?, val text: String, val avatar: ImageBitmap?)

data class NotificationProgress(val fraction: Float, val isIndeterminate: Boolean)

data class NotificationAction(val title: String, val intent: PendingIntent, val remoteInput: RemoteInput?)

data class NotificationItem(
    val key: String,
    val packageName: String,
    val channelId: String?,
    val appName: String,
    val smallIcon: ImageBitmap?,
    val color: Int,
    val title: String,
    val text: String,
    val time: Long,
    val largeIcon: ImageBitmap?,
    val bigText: String?,
    val picture: ImageBitmap?,
    val inboxLines: List<String>,
    val messages: List<NotificationMessage>,
    val isGroupConversation: Boolean,
    val conversationIcon: ImageBitmap?,
    val actions: List<NotificationAction>,
    val progress: NotificationProgress?,
    val customView: RemoteViews?,
    val bigCustomView: RemoteViews?,
    val groupKey: String = "",
    val contentIntent: PendingIntent?,
    val isClearable: Boolean,
    val isAutoCancel: Boolean,
    val isSilent: Boolean = false,
    val replies: List<String> = emptyList(),
)

object Notifications {
    private val mutableItems = MutableStateFlow<List<NotificationItem>>(emptyList())
    val items: StateFlow<List<NotificationItem>> = mutableItems

    private var listener: NotificationListenerService? = null
    private val cache = mutableMapOf<String, Pair<Long, NotificationItem>>()

    fun connect(service: NotificationListenerService) {
        listener = service
        update()
    }

    fun disconnect() {
        listener = null
        cache.clear()
        mutableItems.value = emptyList()
    }

    fun update() {
        val service = listener ?: return
        val active = runCatching { service.activeNotifications }.getOrNull() ?: return
        val ranking = service.currentRanking
        val byKey = active.associateBy { it.key }
        val groupsWithChildren = active.filterNot { it.isGroupSummary() }.map { it.groupKey }.toSet()
        val emptyAutoGroups = active.filter { it.isAutoGroupSummary() && it.groupKey !in groupsWithChildren && it.isClearable }
        if (emptyAutoGroups.isNotEmpty()) service.cancelNotifications(emptyAutoGroups.map { it.key }.toTypedArray())
        val visible = ranking.orderedKeys
            .mapNotNull { byKey[it] }
            .filterNot { it.isMedia() || it.isAutoGroupSummary() || (it.isGroupSummary() && it.groupKey in groupsWithChildren) }
        cache.keys.retainAll(visible.map { it.key }.toSet())
        val rank = NotificationListenerService.Ranking()
        val items = visible.map { sbn ->
            val isSilent = ranking.getRanking(sbn.key, rank) && rank.importance <= NotificationManager.IMPORTANCE_LOW
            val item = itemOf(service, sbn)
            val choices = item.actions.firstNotNullOfOrNull { it.remoteInput }?.choices.orEmpty()
            val replies = (rank.smartReplies + choices).map { it.toString() }.distinct()
            item.copy(isSilent = isSilent, groupKey = sbn.groupKey, replies = replies)
        }
        mutableItems.value = items.filterNot { it.isSilent } + items.filter { it.isSilent }
    }

    fun open(context: Context, item: NotificationItem) {
        item.contentIntent?.let { send(context, it) }
        if (item.isAutoCancel) dismiss(item)
    }

    fun runAction(context: Context, action: NotificationAction) = send(context, action.intent)

    fun reply(context: Context, action: NotificationAction, text: String, isChoice: Boolean = false) {
        val remoteInput = action.remoteInput ?: return
        val results = Bundle().apply { putCharSequence(remoteInput.resultKey, text) }
        val fillIn = Intent()
        RemoteInput.addResultsToIntent(arrayOf(remoteInput), fillIn, results)
        RemoteInput.setResultsSource(fillIn, if (isChoice) RemoteInput.SOURCE_CHOICE else RemoteInput.SOURCE_FREE_FORM_INPUT)
        send(context, action.intent, fillIn)
    }

    private fun send(context: Context, intent: PendingIntent, fillIn: Intent? = null) {
        val options = ActivityOptions.makeBasic().apply {
            if (Build.VERSION.SDK_INT >= 36) {
                setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
            } else if (Build.VERSION.SDK_INT >= 34) {
                @Suppress("DEPRECATION")
                setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            }
        }
        runCatching { intent.send(context, 0, fillIn, null, null, null, options.toBundle()) }
    }

    fun mediaIcon(packageName: String): ImageBitmap? {
        val service = listener ?: return null
        val sbn = runCatching { service.activeNotifications }.getOrNull()
            ?.firstOrNull { it.packageName == packageName && it.isMedia() } ?: return null
        return sbn.notification.smallIcon?.toImage(service, packageName)
    }

    fun dismiss(item: NotificationItem) {
        if (item.isClearable) listener?.cancelNotification(item.key)
    }

    fun snooze(item: NotificationItem, minutes: Int) {
        if (item.isClearable) listener?.snoozeNotification(item.key, minutes * 60_000L)
    }

    fun dismissGroup(groupKey: String) {
        val service = listener ?: return
        val keys = runCatching { service.activeNotifications }.getOrNull().orEmpty()
            .filter { it.groupKey == groupKey && it.isClearable }
            .map { it.key }
        if (keys.isNotEmpty()) service.cancelNotifications(keys.toTypedArray())
    }

    fun clearAll() {
        listener?.cancelAllNotifications()
    }

    private fun itemOf(context: Context, sbn: StatusBarNotification): NotificationItem {
        cache[sbn.key]?.let { (postTime, item) -> if (postTime == sbn.postTime) return item }
        val notification = sbn.notification
        val extras = notification.extras
        val appName = appNameOf(context, sbn)
        val largeIcon = notification.getLargeIcon()?.toImage(context, sbn.packageName)
        val messages = messagesOf(context, extras, sbn.packageName)
        val isGroupConversation = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
        val item = NotificationItem(
            key = sbn.key,
            packageName = sbn.packageName,
            channelId = notification.channelId,
            appName = appName,
            smallIcon = notification.smallIcon?.toImage(context, sbn.packageName),
            color = notification.color,
            title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: appName,
            text = (extras.getCharSequence(Notification.EXTRA_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty(),
            time = notification.`when`.takeIf { it > 0 } ?: sbn.postTime,
            largeIcon = largeIcon,
            bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            picture = pictureOf(context, extras, sbn.packageName),
            inboxLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty().map { it.toString() },
            messages = messages,
            isGroupConversation = isGroupConversation,
            conversationIcon = if (messages.isEmpty()) null else {
                extras.getParcelable(EXTRA_CONVERSATION_ICON, Icon::class.java)?.toImage(context, sbn.packageName)
                    ?: largeIcon
                    ?: messages.lastOrNull { it.sender != null && !isGroupConversation }?.avatar
            },
            actions = notification.actions.orEmpty().mapNotNull { action ->
                val intent = action.actionIntent ?: return@mapNotNull null
                NotificationAction(
                    title = action.title?.toString().orEmpty(),
                    intent = intent,
                    remoteInput = action.remoteInputs?.firstOrNull { it.allowFreeFormInput },
                )
            },
            progress = progressOf(extras),
            customView = notification.contentView?.takeIf { notification.hasCustomTemplate() },
            bigCustomView = notification.bigContentView?.takeIf { notification.hasCustomTemplate() },
            contentIntent = notification.contentIntent,
            isClearable = sbn.isClearable,
            isAutoCancel = notification.flags and Notification.FLAG_AUTO_CANCEL != 0,
        )
        cache[sbn.key] = sbn.postTime to item
        return item
    }

    private fun appNameOf(context: Context, sbn: StatusBarNotification): String {
        sbn.notification.extras.getString(EXTRA_SUBSTITUTE_APP_NAME)?.let { return it }
        val packageManager = context.packageManager
        return runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
    }

    private fun progressOf(extras: Bundle): NotificationProgress? {
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX)
        val isIndeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE)
        if (max <= 0 && !isIndeterminate) return null
        val fraction = if (max > 0) extras.getInt(Notification.EXTRA_PROGRESS).toFloat() / max else 0f
        return NotificationProgress(fraction.coerceIn(0f, 1f), isIndeterminate)
    }

    private fun Notification.hasCustomTemplate(): Boolean {
        val template = extras.getString(Notification.EXTRA_TEMPLATE)
        return template == null || template.endsWith("DecoratedCustomViewStyle")
    }

    private fun pictureOf(context: Context, extras: Bundle, packageName: String): ImageBitmap? {
        val bitmap = extras.getParcelable(Notification.EXTRA_PICTURE, Bitmap::class.java)
        if (bitmap != null) return bitmap.scaledToWidth().asImageBitmap()
        val icon = extras.getParcelable(Notification.EXTRA_PICTURE_ICON, Icon::class.java) ?: return null
        return runCatching {
            icon.loadDrawable(context.packageContextFor(icon, packageName))?.toBitmap()?.scaledToWidth()?.asImageBitmap()
        }.getOrNull()
    }

    private fun messagesOf(context: Context, extras: Bundle, packageName: String): List<NotificationMessage> {
        val bundles = extras.getParcelableArray(Notification.EXTRA_MESSAGES, Parcelable::class.java) ?: return emptyList()
        return Notification.MessagingStyle.Message.getMessagesFromBundleArray(bundles)
            .takeLast(MAX_MESSAGES)
            .map { message ->
                NotificationMessage(
                    sender = message.senderPerson?.name?.toString(),
                    text = message.text?.toString().orEmpty(),
                    avatar = message.senderPerson?.icon?.toImage(context, packageName),
                )
            }
    }

    private fun Icon.toImage(context: Context, packageName: String): ImageBitmap? = runCatching {
        loadDrawable(context.packageContextFor(this, packageName))?.toBitmap(ICON_SIZE, ICON_SIZE)?.asImageBitmap()
    }.getOrNull()

    private fun Context.packageContextFor(icon: Icon, packageName: String) =
        if (icon.type == Icon.TYPE_RESOURCE) createPackageContext(packageName, 0) else this

    private fun Bitmap.scaledToWidth(): Bitmap =
        if (width <= MAX_PICTURE_WIDTH) this
        else Bitmap.createScaledBitmap(this, MAX_PICTURE_WIDTH, height * MAX_PICTURE_WIDTH / width, true)

    private fun StatusBarNotification.isGroupSummary() =
        notification.group != null && notification.flags and Notification.FLAG_GROUP_SUMMARY != 0

    private fun StatusBarNotification.isAutoGroupSummary() = notification.flags and FLAG_AUTOGROUP_SUMMARY != 0

    private fun StatusBarNotification.isMedia(): Boolean {
        val extras = notification.extras
        return extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
            extras.getString(Notification.EXTRA_TEMPLATE).orEmpty().contains("MediaStyle")
    }

    private const val EXTRA_SUBSTITUTE_APP_NAME = "android.substName"
    private const val EXTRA_CONVERSATION_ICON = "android.conversationIcon"
    private const val FLAG_AUTOGROUP_SUMMARY = 0x400
    private const val ICON_SIZE = 128
    private const val MAX_PICTURE_WIDTH = 1080
    private const val MAX_MESSAGES = 5
}
