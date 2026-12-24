package io.raylytics.justmyweather.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.raylytics.justmyweather.MainActivity
import io.raylytics.justmyweather.R
import io.raylytics.justmyweather.data.nws.ActiveAlert

/**
 * Posts a local notification when a personal alert fires. Two channels: a
 * default one that sounds, and a low-importance "quiet" one that doesn't — the
 * worker picks the quiet channel during the user's quiet hours, so an overnight
 * alert is waiting silently rather than waking them.
 *
 * A rule's [AlertSound] picks among them: the phone's sound is the default
 * channel, Silent is the quiet one, and a bundled sound gets a channel of its
 * own, because from Android 8 a channel's sound is fixed when it is created.
 * That channel is created the first time a rule on that sound fires, never up
 * front, so system settings lists only the sounds someone chose. Quiet hours
 * outrank the rule's sound: the quiet channel, whatever it is set to.
 *
 * A rule's notification
 * carries the two snooze buttons ([SnoozeChoice], handled by
 * AlertSnoozeReceiver) unless this firing is its last. A tap on either kind
 * of notification opens the app ([openApp]). Honest about permissions:
 * if the user hasn't granted POST_NOTIFICATIONS (Android 13+), we simply don't
 * post — the worker still updates firing state, so nothing is lost or
 * double-fired.
 */
class AlertNotifier(
    private val context: Context,
) : AlertNotifications {
    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Personal alerts", NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = "Conditions you asked to be told about" },
        )
        // Its own channel at HIGH so the user can tune official hazards
        // separately from their personal rules in system settings — and so
        // these are never accidentally muted along with them.
        manager.createNotificationChannel(
            NotificationChannel(SAFETY_CHANNEL_ID, "Safety alerts", NotificationManager.IMPORTANCE_HIGH),
        )
        // Creating a channel that exists updates only its name and
        // description, so the wording can follow what the channel is for
        // without touching anything the user set on it.
        manager.createNotificationChannel(
            NotificationChannel(QUIET_CHANNEL_ID, "Personal alerts (quiet)", NotificationManager.IMPORTANCE_LOW)
                .apply {
                    description = "Alerts delivered without a sound: during your quiet hours, or set to Silent"
                    enableVibration(false)
                    setSound(null, null)
                },
        )
    }

    /**
     * The channel a rule's notification goes to, created first if it is a
     * bundled sound's and does not exist yet. Creating one that exists
     * changes nothing, so this is safe to call on every alert.
     */
    private fun channelFor(
        sound: AlertSound,
        silent: Boolean,
    ): String {
        if (silent || sound == AlertSound.SILENT) return QUIET_CHANNEL_ID
        val uri = soundUri(context, sound) ?: return CHANNEL_ID
        val id = "${CHANNEL_ID}_${sound.key}"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(id, "Personal alerts (${sound.key})", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply {
                        description = "Alerts set to the ${sound.key} sound"
                        setSound(uri, notificationAudio)
                    },
            )
        }
        return id
    }

    /** Post the alert. [silent] routes to the no-sound channel (quiet hours). */
    override fun notify(rule: AlertRule, decision: FireDecision, silent: Boolean) {
        if (!hasPermission()) return
        val builder =
            NotificationCompat.Builder(context, channelFor(rule.sound, silent))
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle("${rule.subject.label} alert")
                .setContentText(decision.reason)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setContentIntent(openApp())
                .setAutoCancel(true)
        // Android 7 has no channels, so there the sound goes on the
        // notification itself: the bundled file, or the phone's own sound.
        // Quiet hours and Silent set neither, which is silence. From 8 the
        // channel decides and NotificationCompat drops both calls.
        if (!silent && rule.sound != AlertSound.SILENT) {
            val uri = soundUri(context, rule.sound)
            if (uri != null) builder.setSound(uri) else builder.setDefaults(NotificationCompat.DEFAULT_SOUND)
        }
        if (rule.offersSnooze) {
            SnoozeChoice.entries.forEach { choice ->
                // No icon: Android has not drawn action icons since 7.0.
                builder.addAction(0, choice.label, AlertSnoozeReceiver.intent(context, rule.id, choice))
            }
        }
        post(notificationId(rule.id), builder.build())
    }

    /**
     * Post an official NWS safety alert.
     *
     * Deliberately NOT routed through the quiet-hours channel. Quiet hours
     * exist so a personal rule ("tell me when it drops below 35") waits until
     * morning; a tornado warning at 3am is the case where being woken is the
     * entire point, and silencing it would turn a comfort feature into a
     * hazard. Personal rules stay hushed; these do not.
     */
    override fun notifySafety(alert: ActiveAlert) {
        if (!hasPermission()) return
        // NWS sometimes sends no headline; the event name is the one thing
        // always present, so it stands in rather than posting an empty body
        // and an empty expanded view.
        val body = alert.headline.ifBlank { alert.event }
        val notification =
            NotificationCompat.Builder(context, SAFETY_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_notify)
                .setContentTitle(alert.event)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                // Channels carry importance only from API 26; minSdk here is
                // 24, where ensureChannel creates nothing at all. Without
                // these two lines a tornado warning posts at PRIORITY_DEFAULT
                // with no sound on 24/25 — silently, which is the exact
                // opposite of this path's whole purpose. Both are no-ops on
                // O+, where the channel governs instead.
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_VIBRATE)
                .setContentIntent(openApp())
                .setAutoCancel(true)
                .build()
        // Stable id per alert so an update replaces rather than stacks.
        post(alert.id.hashCode(), notification)
    }

    /**
     * What a tap on a notification does: bring the app forward, the way its
     * launcher icon does (the same intent, so an app that is already open
     * comes back where it was). iOS opens the app on a tap by itself. Android
     * does nothing at all without a content intent, and auto-cancel only
     * clears a notification that has one, so until this existed a tapped
     * alert stayed in the shade and nothing opened.
     */
    private fun openApp(): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /**
     * Callers check [hasPermission] first, but the user can revoke
     * POST_NOTIFICATIONS between that check and this call; notify() then
     * throws SecurityException. A revoked permission means "don't notify",
     * so the alert is dropped rather than crashing the background worker.
     */
    private fun post(
        id: Int,
        notification: android.app.Notification,
    ) {
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Permission revoked after the check: nothing to deliver to.
        }
    }

    private fun hasPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        /** The channel a personal alert sounds on. Public because the "Alert
         * sound" row links to its system page (AlertSoundSettings.kt). Never
         * rename it: the user's chosen sound is stored against this id. */
        const val CHANNEL_ID = "personal_alerts"
        private const val QUIET_CHANNEL_ID = "personal_alerts_quiet"
        private const val SAFETY_CHANNEL_ID = "safety_alerts"

        /** One id per rule, so a re-fire updates rather than stacks, and a
         * snooze can take the notification away (AlertSnoozeReceiver). */
        fun notificationId(ruleId: String): Int = ruleId.hashCode()

        /** How a bundled sound plays: as a notification, at notification
         * volume, for both the channel and the preview. */
        val notificationAudio: AudioAttributes =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

        /**
         * A bundled sound's address in res/raw, or null for the phone's
         * sound and silence. By name, not by R.raw id: a channel keeps this
         * address for good, and resource ids may change from one build to
         * the next where names do not.
         */
        fun soundUri(
            context: Context,
            sound: AlertSound,
        ): Uri? {
            val file = sound.file ?: return null
            return Uri.parse("android.resource://${context.packageName}/raw/${file.substringBeforeLast('.')}")
        }
    }
}
