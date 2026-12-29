package com.jmhsg.appmusicestero.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

data class NotificationMediaSnapshot(
    val packageName: String,
    val title: String,
    val artist: String,
    val album: String,
    val artwork: Bitmap?
)

/**
 * Enables access to [android.media.session.MediaSessionManager.getActiveSessions]
 * and also inspects media/Bluetooth notifications as a fallback for aftermarket Q9
 * stereo BT apps that do not publish a full MediaSession.
 */
class MediaNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        onConnectionChanged?.invoke(true)
        // Scan any already-posted active notifications on connect
        try {
            activeNotifications?.forEach { inspectNotification(it) }
        } catch (_: Throwable) {
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        onConnectionChanged?.invoke(false)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        inspectNotification(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        // No-op
    }

    private fun inspectNotification(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return

        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return
        val hasMediaSession = extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        val isTransport = notification.category == Notification.CATEGORY_TRANSPORT
        val lowerPkg = pkg.lowercase()
        val looksLikeBtOrMusic = lowerPkg.contains("bluetooth") ||
            lowerPkg.contains("btmusic") ||
            lowerPkg.contains("avrcp") ||
            lowerPkg.contains("music") ||
            lowerPkg.contains("audio") ||
            lowerPkg.contains("media") ||
            lowerPkg.contains("spotify") ||
            lowerPkg.contains("syu.bt") ||
            lowerPkg.contains("tw.bt") ||
            lowerPkg.contains("fyt") ||
            lowerPkg.contains("xyauto")

        if (!hasMediaSession && !isTransport && !looksLikeBtOrMusic) return

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val artwork = extractLargeIcon(notification)
        onMediaNotification?.invoke(
            NotificationMediaSnapshot(
                packageName = pkg,
                title = title,
                artist = text,
                album = subText,
                artwork = artwork
            )
        )
    }

    @Suppress("DEPRECATION")
    private fun extractLargeIcon(notification: Notification): Bitmap? {
        return try {
            val icon: Icon? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                notification.getLargeIcon()
            } else {
                null
            }
            if (icon != null) {
                val drawable = icon.loadDrawable(this) ?: return null
                if (drawable is BitmapDrawable && drawable.bitmap != null) {
                    return drawable.bitmap
                }
                val w = drawable.intrinsicWidth.coerceAtLeast(1)
                val h = drawable.intrinsicHeight.coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, canvas.width, canvas.height)
                drawable.draw(canvas)
                bmp
            } else {
                notification.largeIcon
            }
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        @Volatile
        var onConnectionChanged: ((Boolean) -> Unit)? = null

        @Volatile
        var onMediaNotification: ((NotificationMediaSnapshot) -> Unit)? = null

        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, MediaNotificationListenerService::class.java)

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val target = componentName(context).flattenToString()
            return flat.split(':').any { it.equals(target, ignoreCase = true) }
        }
    }
}
