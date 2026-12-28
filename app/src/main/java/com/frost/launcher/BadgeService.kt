package com.frost.launcher

import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Notification counts for badges. Android only binds this after the user grants notification access. */
class BadgeService : NotificationListenerService() {
    companion object {
        @Volatile
        var counts: Map<String, Int> = emptyMap()
            private set

        @Volatile
        var connected = false
            private set

        val listeners = mutableListOf<() -> Unit>()
        private var inst: BadgeService? = null

        fun refresh() = inst?.recount()
    }

    override fun onListenerConnected() {
        connected = true
        inst = this
        recount()
    }

    override fun onListenerDisconnected() {
        connected = false
        inst = null
        counts = emptyMap()
        notifyAll0()
    }

    // Ongoing notifications (music, navigation, downloads) are never counted, and some update several times a second,
    // so they're ignored outright instead of re-reading every notification each time.
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn?.isOngoing != true) recount()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn?.isOngoing != true) recount()
    }

    /** counts each app's notifications, leaving out ongoing ones and the summary Android adds to a group */
    private fun recount() {
        val m = HashMap<String, Int>()
        try {
            activeNotifications?.forEach { s ->
                if (!s.isOngoing && (s.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY) == 0)
                    m[s.packageName] = (m[s.packageName] ?: 0) + 1
            }
        } catch (_: Exception) {}
        if (m == counts) return // nothing a badge shows has changed: don't redraw every icon
        counts = m
        notifyAll0()
    }

    private fun notifyAll0() {
        android.os.Handler(android.os.Looper.getMainLooper()).post { listeners.toList().forEach { it() } }
    }
}
