package com.jarvis.personalassistant

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Captures incoming message notifications so JARVIS can read them and send quick replies. */
class JarvisNotificationListener : NotificationListenerService() {

    @Suppress("DEPRECATION")
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return

        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return

        val replyAction = n.actions?.firstOrNull { action ->
            val inputs = action.remoteInputs
            inputs != null && inputs.isNotEmpty()
        }
        if (replyAction == null && n.category != Notification.CATEGORY_MESSAGE) return

        val appLabel = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (e: Exception) {
            sbn.packageName
        }

        MessageStore.add(
            MessageStore.Incoming(
                key = sbn.key,
                app = appLabel,
                sender = title,
                text = text,
                time = sbn.postTime,
                replyAction = replyAction
            )
        )
    }
}
