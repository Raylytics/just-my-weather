package io.raylytics.justmyweather.data.gadgetbridge

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.raylytics.justmyweather.JustMyWeatherApp
import java.util.concurrent.TimeUnit

/**
 * Keeps a paired watch current while the app is closed: fetch the reading as
 * often as the user's "Update every" choice, or every quarter hour when the
 * choice is shorter (RefreshInterval.background), and hand it to Gadgetbridge
 * if the station has reported since the last one, for as long as the hand-off
 * is switched on, and never otherwise. The work itself is
 * [GadgetbridgeExporter.sync]; this is only when it runs.
 *
 * Shaped like AlertWorker on purpose, so the app's two periodic jobs read the
 * same way.
 */
class GadgetbridgeWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        when ((applicationContext as JustMyWeatherApp).container.gadgetbridgeExporter.sync()) {
            GadgetbridgeExporter.Outcome.DONE -> Result.success()
            GadgetbridgeExporter.Outcome.RETRY -> Result.retry()
        }

    companion object {
        private const val UNIQUE_NAME = "gadgetbridge-sync"

        /**
         * Schedule the periodic sync while the switch is on, cancel it when
         * it is off: an install with no watch does no background work.
         *
         * Turning the switch on needs no separate "send now": WorkManager
         * runs a newly enqueued periodic job's first period at once (seen on
         * the API 35 emulator, 2026-12-01), so the watch shows the app's
         * reading as soon as there is a network. UPDATE keeps the running
         * schedule when nothing changed, so re-asserting it on every launch
         * neither restarts the period nor sends again, while a changed
         * [minutes] takes effect.
         */
        fun sync(context: Context, enabled: Boolean, minutes: Int) {
            val work = WorkManager.getInstance(context)
            if (!enabled) {
                work.cancelUniqueWork(UNIQUE_NAME)
                return
            }
            val request =
                PeriodicWorkRequestBuilder<GadgetbridgeWorker>(minutes.toLong(), TimeUnit.MINUTES)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
            work.enqueueUniquePeriodicWork(UNIQUE_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
