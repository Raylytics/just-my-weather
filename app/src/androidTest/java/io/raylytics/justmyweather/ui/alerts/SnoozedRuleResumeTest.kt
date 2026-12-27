package io.raylytics.justmyweather.ui.alerts

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.raylytics.justmyweather.alerts.AlertRule
import io.raylytics.justmyweather.alerts.AlertSettings
import io.raylytics.justmyweather.alerts.AlertSubject
import io.raylytics.justmyweather.alerts.Comparison
import io.raylytics.justmyweather.view.WeatherField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/**
 * The way out of a snooze stays on the screen.
 *
 * Written for a real sighting (the iPhone simulator, 2026-12-26, after each
 * snooze button was pressed on an alert's notification): a rule snoozed
 * until the morning read "Snoozed until tomorrow, 7:00 AM" with no Resume
 * button at all, and one snoozed for an hour had Resume broken over two
 * lines. The text was measured first and took the row.
 *
 * A 360 dp column stands in for a narrow phone. Finding the button proves
 * nothing, since it is composed in both layouts: what tells a button from a
 * sliver is that it is displayed and that its word is laid out whole.
 */
class SnoozedRuleResumeTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun showRuleSnoozedFor(time: Duration) {
        val rule =
            AlertRule(
                id = "cold",
                subject = AlertSubject.Field(WeatherField.TEMPERATURE),
                comparison = Comparison.BELOW,
                threshold = 35.0,
                snoozedUntil = Clock.System.now() + time,
            )
        compose.setContent {
            Box(Modifier.width(360.dp)) {
                AlertsScreen(
                    rules = listOf(rule),
                    settings = AlertSettings(),
                    onAdd = { _, _, _, _, _ -> },
                    onToggle = {},
                    onDelete = {},
                    onSetQuietHours = {},
                    onSetQuietWindow = { _, _ -> },
                    onSetSafetyNotifications = {},
                    onSetPollCadence = {},
                    onDone = {},
                )
            }
        }
    }

    /** Resume is on the screen, on one line, with none of it cut off. */
    private fun assertResumeIsWhole() {
        compose.onNodeWithTag("resumeRule").assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        compose
            .onNodeWithText("Resume", useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        val resume = layouts.single()
        assertEquals("lines Resume is drawn on", 1, resume.lineCount)
        // The width the word was given against the width its one line needs.
        // Not hasVisualOverflow: read through semantics, that flag compares
        // the text with the room it was offered, and is true for any text
        // narrower than that.
        val needs = resume.multiParagraph.maxIntrinsicWidth
        assertTrue("Resume is cut off: ${resume.size.width} px wide, needs $needs", resume.size.width >= needs)
        // The words gave way, they did not go: when the snooze ends is the
        // other half of the line.
        compose.onNodeWithTag("ruleSnoozed").assertIsDisplayed()
    }

    @Test
    fun resumeIsWholeBesideAnHoursSnooze() {
        showRuleSnoozedFor(1.hours)
        assertResumeIsWhole()
    }

    /** The longer text: "Snoozed until tomorrow, 7:00 AM". */
    @Test
    fun resumeIsWholeBesideASnoozeUntilTomorrow() {
        showRuleSnoozedFor(24.hours)
        assertResumeIsWhole()
    }
}
