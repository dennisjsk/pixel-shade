package dev.pixelshade.media

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dev.pixelshade.notifications.Notifications

class MediaListener : NotificationListenerService() {
    override fun onListenerConnected() = Notifications.connect(this)

    override fun onListenerDisconnected() = Notifications.disconnect()

    override fun onNotificationPosted(sbn: StatusBarNotification) = Notifications.update()

    override fun onNotificationRemoved(sbn: StatusBarNotification) = Notifications.update()

    override fun onNotificationRankingUpdate(rankingMap: RankingMap) = Notifications.update()
}
