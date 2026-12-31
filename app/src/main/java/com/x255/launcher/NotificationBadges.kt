package com.x255.launcher

import android.app.Notification
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.NotificationListenerService.Ranking
import android.service.notification.NotificationListenerService.RankingMap
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat

/** Counts kept in memory only; nothing about notifications is saved. */
object NotificationBadgeManager {
    var counts by mutableStateOf(emptyMap<String, Int>())

    fun granted(context: Context) =
        context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
}

/**
 * Android calls this once the user allows notification access. It reads the app, the count
 * and whether a dot is wanted. It never reads titles, text or senders.
 */
class NotificationBadgeService : NotificationListenerService() {
    override fun onListenerConnected() = refresh()
    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()
    override fun onNotificationRankingUpdate(rankingMap: RankingMap?) = refresh()
    override fun onListenerDisconnected() { NotificationBadgeManager.counts = emptyMap() }

    private fun refresh() {
        runCatching {
            val ranking = currentRanking
            val entry = Ranking()
            NotificationBadgeManager.counts = countsFor(activeNotifications.map { sbn ->
                val known = ranking.getRanking(sbn.key, entry)
                Posted(sbn.packageName, sbn.notification.number, sbn.isOngoing,
                    sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                    !known || entry.canShowBadge())
            })
        }
    }
}
