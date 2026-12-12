package io.raylytics.justmyweather.alerts

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import io.raylytics.justmyweather.JustMyWeatherApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * A personal alert's snooze buttons ("Snooze 1 hour", "Until tomorrow
 * morning") land here. The notification goes at once; the snooze itself is
 * the shared [AlertSnoozer], which writes it beside the rule so it outlives
 * the next poll and a reboot. iOS does the same from its notification
 * delegate (iosApp/…/App/JustMyWeatherApp.swift).
 */
class AlertSnoozeReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val ruleId = intent.getStringExtra(EXTRA_RULE_ID) ?: return
        val choice = SnoozeChoice.byKey(intent.getStringExtra(EXTRA_CHOICE)) ?: return
        val container = (context.applicationContext as JustMyWeatherApp).container
        NotificationManagerCompat.from(context).cancel(AlertNotifier.notificationId(ruleId))
        // goAsync keeps the process alive for the DataStore write, which is
        // suspending and must not run on the main thread.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                container.alertSnoozer.snooze(ruleId, choice)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION = "io.raylytics.justmyweather.action.SNOOZE_ALERT"
        private const val EXTRA_RULE_ID = "rule_id"
        private const val EXTRA_CHOICE = "choice"

        /** The broadcast one snooze button sends. */
        fun intent(
            context: Context,
            ruleId: String,
            choice: SnoozeChoice,
        ): PendingIntent {
            val intent =
                Intent(context, AlertSnoozeReceiver::class.java)
                    .setAction(ACTION)
                    // The data makes each rule-and-choice pair its own
                    // PendingIntent. Extras don't count when Android matches
                    // PendingIntents, so without it the second button would
                    // reuse the first's, and both would snooze for an hour.
                    .setData(
                        Uri.Builder()
                            .scheme("justmyweather")
                            .authority("snooze")
                            .appendPath(ruleId)
                            .appendPath(choice.key)
                            .build(),
                    ).putExtra(EXTRA_RULE_ID, ruleId)
                    .putExtra(EXTRA_CHOICE, choice.key)
            return PendingIntent.getBroadcast(
                context,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
    }
}
