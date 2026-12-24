package io.raylytics.justmyweather.alerts

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import io.raylytics.justmyweather.data.nws.ActiveAlert
import io.raylytics.justmyweather.view.WeatherField
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * What a posted notification carries, read back from the system. The JVM
 * suite cannot see this: a notification without a content intent builds and
 * posts without complaint, and a tap on it does nothing. Both kinds shipped
 * that way until 2026-12.
 */
class AlertNotifierTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifier = AlertNotifier(context)

    @Before
    fun allowNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            InstrumentationRegistry
                .getInstrumentation()
                .uiAutomation
                .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        notifier.ensureChannel()
    }

    @After
    fun clearNotifications() = manager.cancelAll()

    @Test
    fun aTapOnAPersonalAlertOpensTheApp() {
        val rule = AlertRule("tap-test", AlertSubject.Field(WeatherField.TEMPERATURE), Comparison.ABOVE, 90.0)
        // Silent, so a test run makes no sound on the device.
        notifier.notify(rule, FireDecision(fired = true, reason = "Temperature is 95°", value = 95.0), silent = true)
        assertOpensTheApp(posted(AlertNotifier.notificationId(rule.id)))
    }

    @Test
    fun aTapOnASafetyAlertOpensTheApp() {
        val alert = ActiveAlert("tap-test-safety", "Wind Advisory", "Moderate", "Wind Advisory until 6 PM")
        notifier.notifySafety(alert)
        assertOpensTheApp(posted(alert.id.hashCode()))
    }

    private fun assertOpensTheApp(notification: Notification) {
        val tap = notification.contentIntent
        assertNotNull("no content intent: a tap would do nothing", tap)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) assertTrue("the tap must start an activity", tap.isActivity)
        assertTrue("the tap must clear the notification", notification.flags and Notification.FLAG_AUTO_CANCEL != 0)
    }

    /** Posting is asynchronous: wait for the system to list the notification. */
    private fun posted(id: Int): Notification {
        repeat(50) {
            manager.activeNotifications.firstOrNull { it.id == id }?.let { return it.notification }
            Thread.sleep(100)
        }
        throw AssertionError("notification $id was never posted")
    }
}
