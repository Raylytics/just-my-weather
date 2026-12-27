package io.raylytics.justmyweather.ui.alerts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.raylytics.justmyweather.alerts.AlertRule
import io.raylytics.justmyweather.alerts.AlertSettings
import io.raylytics.justmyweather.alerts.AlertSound
import io.raylytics.justmyweather.alerts.AlertSubject
import io.raylytics.justmyweather.alerts.AlertWindow
import io.raylytics.justmyweather.alerts.BackgroundAlerts
import io.raylytics.justmyweather.alerts.Comparison
import io.raylytics.justmyweather.alerts.FireLimit
import io.raylytics.justmyweather.resources.Res
import io.raylytics.justmyweather.resources.alerts_add_alert
import io.raylytics.justmyweather.resources.alerts_alert_created
import io.raylytics.justmyweather.resources.alerts_alert_sound
import io.raylytics.justmyweather.resources.alerts_all_alerts
import io.raylytics.justmyweather.resources.alerts_background_best_effort
import io.raylytics.justmyweather.resources.alerts_background_refresh_off
import io.raylytics.justmyweather.resources.alerts_check_every
import io.raylytics.justmyweather.resources.alerts_choose_android_settings
import io.raylytics.justmyweather.resources.alerts_deliver_silently_00_00
import io.raylytics.justmyweather.resources.alerts_ends
import io.raylytics.justmyweather.resources.alerts_no_alerts_yet_only
import io.raylytics.justmyweather.resources.alerts_notify
import io.raylytics.justmyweather.resources.alerts_notify_me_safety_alerts
import io.raylytics.justmyweather.resources.alerts_official_weather_warnings_come
import io.raylytics.justmyweather.resources.alerts_resume
import io.raylytics.justmyweather.resources.alerts_silent_00_00
import io.raylytics.justmyweather.resources.alerts_snoozed_until
import io.raylytics.justmyweather.resources.alerts_snoozed_until_tomorrow
import io.raylytics.justmyweather.resources.alerts_sound_chime
import io.raylytics.justmyweather.resources.alerts_sound_chime_detail
import io.raylytics.justmyweather.resources.alerts_sound_default
import io.raylytics.justmyweather.resources.alerts_sound_default_detail
import io.raylytics.justmyweather.resources.alerts_sound_default_set_below
import io.raylytics.justmyweather.resources.alerts_sound_line
import io.raylytics.justmyweather.resources.alerts_sound_play
import io.raylytics.justmyweather.resources.alerts_sound_quiet_hours
import io.raylytics.justmyweather.resources.alerts_sound_silent
import io.raylytics.justmyweather.resources.alerts_sound_silent_detail
import io.raylytics.justmyweather.resources.alerts_sound_title
import io.raylytics.justmyweather.resources.alerts_start_end_can
import io.raylytics.justmyweather.resources.alerts_starts
import io.raylytics.justmyweather.resources.alerts_these_apply_every_alert
import io.raylytics.justmyweather.resources.alerts_tornado_severe_storm_hurricane
import io.raylytics.justmyweather.resources.alerts_value
import io.raylytics.justmyweather.resources.common_add
import io.raylytics.justmyweather.resources.common_alerts
import io.raylytics.justmyweather.resources.common_cancel
import io.raylytics.justmyweather.resources.common_done
import io.raylytics.justmyweather.resources.common_quiet_hours
import io.raylytics.justmyweather.resources.common_remove
import io.raylytics.justmyweather.resources.common_save
import io.raylytics.justmyweather.ui.dismissKeyboardOnTap
import io.raylytics.justmyweather.ui.exposeTestTags
import io.raylytics.justmyweather.ui.scrollbar
import io.raylytics.justmyweather.ui.theme.LocalConventions
import io.raylytics.justmyweather.ui.theme.chipBorder
import io.raylytics.justmyweather.ui.theme.textButtonColors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/**
 * Personal alerts: the user's own rules about everyday conditions. Quiet by
 * default — an install with no rules shows a calm empty state and never nags.
 * The builder is one line: pick a field, above/below, a number. These are
 * deliberately not hazard warnings (that's the sibling app) — they're "tell me
 * when it's jacket weather", on the user's terms.
 */
@Composable
fun AlertsScreen(
    rules: List<AlertRule>,
    settings: AlertSettings,
    onAdd: (AlertSubject, Comparison, Double, AlertWindow, FireLimit) -> Unit,
    onToggle: (String) -> Unit,
    onDelete: (String) -> Unit,
    onSetQuietHours: (Boolean) -> Unit,
    onSetQuietWindow: (Int, Int) -> Unit,
    onSetSafetyNotifications: (Boolean) -> Unit,
    onSetPollCadence: (Int) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    /** False outside NWS territory (no official alerts there); null while
     * unknown, which offers the switch as before. */
    officialAlertsHere: Boolean? = null,
    /** One-shot confirmations from the view model; see [AlertsEvent]. */
    events: Flow<AlertsEvent> = emptyFlow(),
    /** How dependably background checks run here; anything but RELIABLE
     * is said up front (iOS). */
    backgroundAlerts: BackgroundAlerts = BackgroundAlerts.RELIABLE,
    /** Opens the system's page for the sound a personal alert makes. Null
     * where the system has no such page (iOS, Android before 8), and the row
     * is then not drawn. */
    onChooseSound: (() -> Unit)? = null,
    /** Ends a rule's snooze (set from its notification). */
    onResume: (String) -> Unit = {},
    /** Sets the sound a rule's notification makes. */
    onSetSound: (String, AlertSound) -> Unit = { _, _ -> },
    /** Plays a sound the app ships, once, for the sound picker's Play
     * button. Null where the host cannot, and Play is then not offered. */
    onPreviewSound: ((AlertSound) -> Unit)? = null,
) {
    // The one piece of feedback this screen gives beyond its own state: a
    // brief "Alert created" at the foot of the screen. The new rule row does
    // appear in the list, but it renders ABOVE the form the user just filled
    // in, so on any phone it lands off-screen and the tap looks like a no-op.
    val snackbar = remember { SnackbarHostState() }
    val alertCreated = stringResource(Res.string.alerts_alert_created)
    // The rule whose sound is being chosen, by id: the list can change under
    // the dialog (the worker writes it too), and an id still finds the rule.
    var choosingSoundFor by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                AlertsEvent.RULE_ADDED -> snackbar.showSnackbar(alertCreated)
            }
        }
    }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        // MainActivity already pads for the system bars; letting Scaffold add
        // its own would double the gap under the status bar.
        contentWindowInsets = WindowInsets(0),
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(snackbarData = data, modifier = Modifier.testTag("alertCreated"))
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).dismissKeyboardOnTap()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(Res.string.common_alerts), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onDone) { Text(stringResource(Res.string.common_done)) }
            }

            BackgroundAlertsNotice(backgroundAlerts)

            if (rules.isEmpty()) {
                Text(
                    text = stringResource(Res.string.alerts_no_alerts_yet_only),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                )
            } else {
                rules.forEach { rule ->
                    RuleRow(
                        rule = rule,
                        onToggle = { onToggle(rule.id) },
                        onResume = { onResume(rule.id) },
                        onChooseSound = { choosingSoundFor = rule.id },
                        onDelete = { onDelete(rule.id) },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
            }
            rules.firstOrNull { it.id == choosingSoundFor }?.let { rule ->
                SoundDialog(
                    current = rule.sound,
                    // Where the "Alert sound" row exists, the default sound
                    // is whatever the user set there, and the picker says so.
                    defaultIsSetBelow = onChooseSound != null,
                    quietHoursOn = settings.quietHoursEnabled,
                    onPreview = onPreviewSound,
                    onDismiss = { choosingSoundFor = null },
                    onSave = { sound ->
                        onSetSound(rule.id, sound)
                        choosingSoundFor = null
                    },
                )
            }

            AddRuleForm(onAdd = onAdd, chanceOfRainAvailable = officialAlertsHere != false)

            HorizontalDivider(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            // Everything below applies to every alert, not the one just built.
            // Said in words, not just a divider: with the builder directly
            // above, quiet hours and the cadence read as more fields of the
            // same form, and a user would reasonably expect "Add" to need them.
            Text(stringResource(Res.string.alerts_all_alerts), style = MaterialTheme.typography.titleMedium)
            Text(
                text = stringResource(Res.string.alerts_these_apply_every_alert),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
            )
            onChooseSound?.let { SoundRow(onChooseSound = it) }
            QuietHoursRow(
                settings = settings,
                onSetQuietHours = onSetQuietHours,
                onSetQuietWindow = onSetQuietWindow,
            )
            CadenceRow(selected = settings.pollMinutes, onSelect = onSetPollCadence)
            if (officialAlertsHere == false) {
                // The honest version of a switch that could never fire.
                Text(
                    text =
                        stringResource(Res.string.alerts_official_weather_warnings_come),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp).testTag("safetyUnavailable"),
                )
            } else {
                SafetyAlertsRow(
                    enabled = settings.safetyNotifications,
                    onChange = onSetSafetyNotifications,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CadenceRow(
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(Res.string.alerts_check_every), style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AlertSettings.POLL_CHOICES.forEach { minutes ->
                FilterChip(
                    selected = minutes == selected,
                    border = chipBorder(minutes == selected),
                    onClick = { onSelect(minutes) },
                    label = { Text(AlertSettings.pollLabel(minutes)) },
                )
            }
        }
    }
}

/**
 * Official NWS safety alerts — tornado, severe storm, hurricane, dangerous
 * heat, poor air quality. Off by default: the banner on the glance is passive,
 * but a notification interrupts, so this is opted into rather than discovered.
 *
 * The copy says these ignore quiet hours, because they do and that is a
 * surprise worth spending a line on: quiet hours exist so a personal rule
 * waits until morning, whereas a tornado warning at 3am is precisely when
 * being woken is the point.
 */
@Composable
private fun SafetyAlertsRow(
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(Res.string.alerts_notify_me_safety_alerts), style = MaterialTheme.typography.bodyMedium)
            Text(
                text = stringResource(Res.string.alerts_tornado_severe_storm_hurricane),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onChange,
            modifier = Modifier.testTag("safetyNotifications"),
        )
    }
}

/**
 * The sound a personal alert makes. A door to the system's page, not a picker
 * of its own: Android keeps the sound on the notification channel, where the
 * user can choose any tone on the phone and the app cannot change it
 * afterwards. Shown first under "For all alerts" because it is the setting
 * people come looking for, and the system's own route to it is easy to miss
 * (some phones hide it entirely).
 *
 * The second line is in the accent for the same reason the quiet window is:
 * it is the affordance. The whole row takes the tap.
 */
@Composable
private fun SoundRow(onChooseSound: () -> Unit) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button, onClick = onChooseSound)
                .minimumInteractiveComponentSize()
                .padding(vertical = 6.dp)
                .testTag("alertSound"),
    ) {
        Text(stringResource(Res.string.alerts_alert_sound), style = MaterialTheme.typography.bodyMedium)
        Text(
            text = stringResource(Res.string.alerts_choose_android_settings),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun QuietHoursRow(
    settings: AlertSettings,
    onSetQuietHours: (Boolean) -> Unit,
    onSetQuietWindow: (Int, Int) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(Res.string.common_quiet_hours), style = MaterialTheme.typography.bodyMedium)
            // The window is the affordance: tapping the range edits it. In the
            // accent because it IS interactive — the one place on this screen
            // where that colour is earned by a line of text.
            //
            // Editable whether or not quiet hours are on, so the window can be
            // set before switching it on rather than only afterwards.
            Text(
                // Zero-padded 24h clock, e.g. "07:00" — reads as a clean time range.
                text =
                    stringResource(
                        Res.string.alerts_deliver_silently_00_00,
                        twoDigits(settings.quietStartHour),
                        twoDigits(settings.quietEndHour),
                    ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                // labelMedium is 13sp on an 18sp line, so a bare clickable Text
                // is an ~18dp target — well under the 48dp minimum, and sitting
                // directly under the "Quiet hours" label with nothing between
                // them. Every other control here (Switch, chips, buttons) gets
                // Material's minimumInteractiveComponentSize for free; a raw
                // Text does not, so it is applied by hand. This is the ONLY
                // route to the picker, so a tap landing a few dp high must not
                // silently do nothing.
                //
                // Role.Button so TalkBack announces a button rather than
                // generic clickable text. Padding is inside the clickable, so
                // the touch area grows with it rather than around it.
                modifier =
                    Modifier
                        .clip(MaterialTheme.shapes.small)
                        .clickable(role = Role.Button) { editing = true }
                        .minimumInteractiveComponentSize()
                        .padding(vertical = 4.dp)
                        .testTag("quietWindow"),
            )
        }
        Switch(
            checked = settings.quietHoursEnabled,
            onCheckedChange = onSetQuietHours,
            modifier = Modifier.testTag("quietHours"),
        )
    }
    if (editing) {
        QuietWindowDialog(
            startHour = settings.quietStartHour,
            endHour = settings.quietEndHour,
            onDismiss = { editing = false },
            onSave = { start, end ->
                onSetQuietWindow(start, end)
                editing = false
            },
        )
    }
}

/**
 * Pick the quiet window as two whole hours. Hours, not a full time picker,
 * because the stored window is hour-granular — offering minutes would let the
 * user set 22:30 and silently keep 22:00.
 *
 * A window that wraps midnight is normal here (22 → 07) and needs no special
 * handling in the UI; [AlertSettings.isQuietAt] already understands it. The one
 * combination refused is start == end, which would silence nothing while the
 * toggle claimed otherwise.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun QuietWindowDialog(
    startHour: Int,
    endHour: Int,
    onDismiss: () -> Unit,
    onSave: (Int, Int) -> Unit,
) {
    var start by rememberSaveable { mutableIntStateOf(startHour) }
    var end by rememberSaveable { mutableIntStateOf(endHour) }
    val valid = start != end
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.common_quiet_hours)) },
        text = {
            // A Dialog renders in its OWN window, outside the Box in
            // MainActivity that sets testTagsAsResourceId — so testTags inside
            // here are invisible to UI tests unless the flag is set again on
            // this subtree. Found the hard way: the picker looked perfect on
            // screen while every tag selector reported "element not found".
            // Any future dialog needs this line too.
            val scroll = rememberScrollState()
            Column(
                modifier =
                    Modifier
                        .scrollbar(scroll, gutter = 12.dp)
                        .verticalScroll(scroll)
                        .exposeTestTags(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(Res.string.alerts_starts), style = MaterialTheme.typography.labelMedium)
                HourGrid(prefix = "start", selected = start, onSelect = { start = it })
                Text(stringResource(Res.string.alerts_ends), style = MaterialTheme.typography.labelMedium)
                HourGrid(prefix = "end", selected = end, onSelect = { end = it })
                Text(
                    text =
                        if (valid) {
                            stringResource(Res.string.alerts_silent_00_00, twoDigits(start), twoDigits(end))
                        } else {
                            stringResource(Res.string.alerts_start_end_can)
                        },
                    style = MaterialTheme.typography.labelMedium,
                    color =
                        if (valid) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                )
            }
        },
        confirmButton = {
            // Separate slot from the Column above, hence its own flag.
            TextButton(
                onClick = { onSave(start, end) },
                enabled = valid,
                colors = textButtonColors(),
                modifier =
                    Modifier
                        .exposeTestTags()
                        .testTag("saveQuietWindow"),
            ) { Text(stringResource(Res.string.common_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.common_cancel)) } },
    )
}

/**
 * 24 hour chips, labelled on the same 24h clock as the row they edit.
 *
 * [prefix] namespaces the testTags. Both grids are on screen at once, so a bare
 * "hour_23" would match twice and any selector picking "the first" would
 * silently drive the wrong one — the same ambiguity that once installed a build
 * onto the wrong device here.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HourGrid(
    prefix: String,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (0..23).forEach { hour ->
            FilterChip(
                selected = hour == selected,
                border = chipBorder(hour == selected),
                onClick = { onSelect(hour) },
                label = { Text(twoDigits(hour)) },
                modifier = Modifier.testTag("${prefix}_hour_$hour"),
            )
        }
    }
}

@Composable
private fun RuleRow(
    rule: AlertRule,
    onToggle: () -> Unit,
    onResume: () -> Unit,
    onChooseSound: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = rule.summary(LocalConventions.current),
                style = MaterialTheme.typography.bodyMedium,
                color =
                    if (rule.enabled) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
            )
            // How often it may fire, and where it stands. A spent rule reads
            // "Done" here with its switch off — flipping the switch re-arms it.
            Text(
                text = rule.limitSummary,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("ruleLimit"),
            )
            // The sound, as a button: the one way to change it, for a new
            // rule and for every rule made before sounds existed.
            TextButton(
                onClick = onChooseSound,
                contentPadding = PaddingValues(0.dp),
                colors = textButtonColors(),
                modifier = Modifier.testTag("ruleSound"),
            ) {
                Text(
                    text = stringResource(Res.string.alerts_sound_line, soundName(rule.sound)),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            SnoozedLine(rule, onResume)
        }
        TextButton(
            onClick = onDelete,
            modifier = Modifier.testTag("removeRule"),
        ) { Text(stringResource(Res.string.common_remove)) }
        Switch(
            checked = rule.enabled,
            onCheckedChange = { onToggle() },
            modifier = Modifier.testTag("toggleRule"),
        )
    }
}

/**
 * "Snoozed until 7:00 AM", with a way out, while a snooze chosen on the
 * rule's notification holds it back. Nothing for a rule that is off or whose
 * snooze has run out. The clock is read as the row draws, so a snooze that
 * runs out while the screen is open shows until the list next changes.
 */
@Composable
private fun SnoozedLine(
    rule: AlertRule,
    onResume: () -> Unit,
) {
    val until = rule.snoozedUntil ?: return
    val now = Clock.System.now()
    if (!rule.enabled || !rule.isSnoozedAt(now)) return
    // The phone's zone, as the snooze itself was set in it (AlertSnoozer).
    val zone = TimeZone.currentSystemDefault()
    val time = LocalConventions.current.clock(until, zone)
    val tomorrow = until.toLocalDateTime(zone).date > now.toLocalDateTime(zone).date
    Row(verticalAlignment = Alignment.CenterVertically) {
        // The text takes what Resume leaves, and wraps there. Measured first,
        // as it used to be, "Snoozed until tomorrow, 7:00 AM" filled a
        // phone-width row and left the button no width at all: the one way
        // out of a snooze was not on the screen.
        Text(
            text =
                stringResource(
                    if (tomorrow) Res.string.alerts_snoozed_until_tomorrow else Res.string.alerts_snoozed_until,
                    time,
                ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false).testTag("ruleSnoozed"),
        )
        TextButton(
            onClick = onResume,
            modifier = Modifier.testTag("resumeRule"),
        ) { Text(stringResource(Res.string.alerts_resume), maxLines = 1, softWrap = false) }
    }
}

/**
 * Chooses one rule's sound. Play sounds a bundled sound as the alert would;
 * nothing changes until Save. Said here because it surprises: during quiet
 * hours every alert arrives silently, whatever its sound.
 */
@Composable
private fun SoundDialog(
    current: AlertSound,
    defaultIsSetBelow: Boolean,
    quietHoursOn: Boolean,
    onPreview: ((AlertSound) -> Unit)?,
    onDismiss: () -> Unit,
    onSave: (AlertSound) -> Unit,
) {
    // Saved by key: a plain string survives on both platforms.
    var chosenKey by rememberSaveable { mutableStateOf(current.key) }
    val chosen = AlertSound.byKey(chosenKey) ?: current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.alerts_sound_title)) },
        text = {
            // Its own window, so its testTags need exposing again (as in
            // QuietWindowDialog).
            Column(modifier = Modifier.selectableGroup().exposeTestTags()) {
                AlertSound.entries.forEach { sound ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = sound == chosen,
                                    role = Role.RadioButton,
                                    onClick = { chosenKey = sound.key },
                                ).padding(vertical = 4.dp)
                                .testTag("sound_${sound.key}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = sound == chosen, onClick = null)
                        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(soundName(sound), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = soundDetail(sound, defaultIsSetBelow),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (sound.isBundled && onPreview != null) {
                            TextButton(
                                onClick = { onPreview(sound) },
                                colors = textButtonColors(),
                                modifier = Modifier.testTag("play_${sound.key}"),
                            ) { Text(stringResource(Res.string.alerts_sound_play)) }
                        }
                    }
                }
                if (quietHoursOn) {
                    Text(
                        text = stringResource(Res.string.alerts_sound_quiet_hours),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(chosen) },
                colors = textButtonColors(),
                modifier =
                    Modifier
                        .exposeTestTags()
                        .testTag("saveSound"),
            ) { Text(stringResource(Res.string.common_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.common_cancel)) } },
    )
}

@Composable
private fun soundName(sound: AlertSound): String =
    stringResource(
        when (sound) {
            AlertSound.SYSTEM_DEFAULT -> Res.string.alerts_sound_default
            AlertSound.SILENT -> Res.string.alerts_sound_silent
            AlertSound.CHIME -> Res.string.alerts_sound_chime
        },
    )

@Composable
private fun soundDetail(
    sound: AlertSound,
    defaultIsSetBelow: Boolean,
): String =
    stringResource(
        when (sound) {
            AlertSound.SYSTEM_DEFAULT ->
                if (defaultIsSetBelow) {
                    Res.string.alerts_sound_default_set_below
                } else {
                    Res.string.alerts_sound_default_detail
                }
            AlertSound.SILENT -> Res.string.alerts_sound_silent_detail
            AlertSound.CHIME -> Res.string.alerts_sound_chime_detail
        },
    )

/** The three ways to answer "how many times?" in the builder. */
private enum class LimitChoice(val label: String) {
    EVERY_TIME("Every time"),
    ONCE("Once"),
    UP_TO("Up to…"),
}

@Composable
private fun AddRuleForm(
    onAdd: (AlertSubject, Comparison, Double, AlertWindow, FireLimit) -> Unit,
    /** False outside NWS territory: MET reports a chance of precipitation
     * only for the Nordics, so a chance-of-rain rule there would never fire
     * — and a rule that silently never fires is worse than none. */
    chanceOfRainAvailable: Boolean = true,
) {
    var window by remember { mutableStateOf(AlertWindow.NOW) }
    var subject by remember { mutableStateOf(AlertSubject.current.first()) }
    var comparison by remember { mutableStateOf(Comparison.BELOW) }
    var thresholdText by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    // Typed in the user's unit; stored canonical (AlertSubject.toCanonical).
    val conventions = LocalConventions.current
    val threshold = thresholdText.toDoubleOrNull()
    var limitChoice by remember { mutableStateOf(LimitChoice.EVERY_TIME) }
    var limitText by remember { mutableStateOf("") }
    // Only "Up to…" needs the number, and only a number in range makes a rule.
    val limit: FireLimit? =
        when (limitChoice) {
            LimitChoice.EVERY_TIME -> FireLimit.UNLIMITED
            LimitChoice.ONCE -> FireLimit.ONCE
            LimitChoice.UP_TO -> limitText.toIntOrNull()?.takeIf { it in 1..FireLimit.MAX }?.let(FireLimit::times)
        }

    // A forecast window narrows the subjects to what the forecast carries
    // (temperature, wind, plus chance of rain); "right now" offers every
    // current reading. Subjects are matched by key so the chip stays selected
    // across the Field/PrecipChance wrapping.
    val subjects =
        when {
            !window.isForecast -> AlertSubject.current
            chanceOfRainAvailable -> AlertSubject.forecast
            else -> AlertSubject.forecast - AlertSubject.PrecipChance
        }
    LaunchedEffect(window) {
        if (subjects.none { it.key == subject.key }) subject = subjects.first()
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(Res.string.alerts_add_alert), style = MaterialTheme.typography.labelMedium)

        ChipRow(
            options = AlertWindow.entries,
            selected = window,
            label = { it.label },
            onSelect = { window = it },
        )
        ChipRow(
            options = subjects,
            selected = subject,
            label = { it.label },
            onSelect = { subject = it },
        )
        ChipRow(
            options = Comparison.entries,
            selected = comparison,
            label = { it.word.replaceFirstChar(Char::uppercase) },
            onSelect = { comparison = it },
        )

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = thresholdText,
                onValueChange = { thresholdText = it },
                placeholder = { Text(stringResource(Res.string.alerts_value)) },
                suffix = { Text(subject.unitLabel(conventions)) },
                singleLine = true,
                keyboardOptions =
                    KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier.weight(1f).testTag("thresholdValue"),
            )
            TextButton(
                onClick = {
                    val chosen = limit ?: return@TextButton
                    threshold?.let {
                        onAdd(subject, comparison, subject.toCanonical(it, conventions), window, chosen)
                        thresholdText = ""
                        // The rule is made: put the keyboard away so the new
                        // row and the rest of the form are not left under it.
                        focus.clearFocus()
                    }
                },
                enabled = threshold != null && limit != null,
                colors = textButtonColors(),
                modifier = Modifier.testTag("addRule"),
            ) {
                Text(stringResource(Res.string.common_add))
            }
        }

        // How many times it may fire. Every time is the default and what every
        // rule did before this existed; the other two are for alerts that are
        // really reminders ("tell me the first frost") or that should not keep
        // nagging through a week of the same weather.
        Text(stringResource(Res.string.alerts_notify), style = MaterialTheme.typography.labelMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipRow(
                options = LimitChoice.entries,
                selected = limitChoice,
                label = { it.label },
                onSelect = { limitChoice = it },
            )
            if (limitChoice == LimitChoice.UP_TO) {
                OutlinedTextField(
                    value = limitText,
                    // Two digits at most: FireLimit.MAX is 99, and refusing a
                    // third keystroke is clearer than an error line.
                    onValueChange = { text -> if (text.length <= 2 && text.all(Char::isDigit)) limitText = text },
                    placeholder = { Text("times") },
                    singleLine = true,
                    keyboardOptions =
                        KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    modifier = Modifier.width(96.dp).testTag("limitTimes"),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipRow(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = option == selected,
                border = chipBorder(option == selected),
                onClick = { onSelect(option) },
                label = { Text(label(option)) },
            )
        }
    }
}

/** An hour as a clock writes it: 7 → "07". */
private fun twoDigits(hour: Int): String = hour.toString().padStart(2, '0')

/** Said once, above everything, when background checks are not on a clock
 * the app controls: quietly when iOS merely decides the timing, plainly in
 * the accent colour when Background App Refresh is off and nothing runs. */
@Composable
private fun BackgroundAlertsNotice(backgroundAlerts: BackgroundAlerts) {
    val (text, color) =
        when (backgroundAlerts) {
            BackgroundAlerts.RELIABLE -> return
            BackgroundAlerts.BEST_EFFORT ->
                stringResource(Res.string.alerts_background_best_effort) to MaterialTheme.colorScheme.onSurfaceVariant
            BackgroundAlerts.REFRESH_OFF ->
                stringResource(Res.string.alerts_background_refresh_off) to MaterialTheme.colorScheme.primary
        }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp).testTag("background-alerts-notice"),
    )
}
