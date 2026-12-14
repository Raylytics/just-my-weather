package io.raylytics.justmyweather.ui.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.raylytics.justmyweather.data.ProfilesState
import io.raylytics.justmyweather.profiles.CustomizeProfile
import io.raylytics.justmyweather.profiles.CustomizeProfiles
import io.raylytics.justmyweather.resources.Res
import io.raylytics.justmyweather.resources.common_cancel
import io.raylytics.justmyweather.resources.common_done
import io.raylytics.justmyweather.resources.common_save
import io.raylytics.justmyweather.resources.profiles_delete
import io.raylytics.justmyweather.resources.profiles_delete_body
import io.raylytics.justmyweather.resources.profiles_delete_title
import io.raylytics.justmyweather.resources.profiles_edit
import io.raylytics.justmyweather.resources.profiles_edit_title
import io.raylytics.justmyweather.resources.profiles_full
import io.raylytics.justmyweather.resources.profiles_intro
import io.raylytics.justmyweather.resources.profiles_name
import io.raylytics.justmyweather.resources.profiles_name_is_target
import io.raylytics.justmyweather.resources.profiles_name_taken
import io.raylytics.justmyweather.resources.profiles_none
import io.raylytics.justmyweather.resources.profiles_rename
import io.raylytics.justmyweather.resources.profiles_replace
import io.raylytics.justmyweather.resources.profiles_replaces_named
import io.raylytics.justmyweather.resources.profiles_save_current
import io.raylytics.justmyweather.resources.profiles_save_first
import io.raylytics.justmyweather.resources.profiles_save_title
import io.raylytics.justmyweather.resources.profiles_showing_now
import io.raylytics.justmyweather.resources.profiles_switch
import io.raylytics.justmyweather.resources.profiles_switch_body
import io.raylytics.justmyweather.resources.profiles_switch_title
import io.raylytics.justmyweather.resources.profiles_title
import io.raylytics.justmyweather.resources.profiles_use
import io.raylytics.justmyweather.ui.dismissKeyboardOnTap
import io.raylytics.justmyweather.ui.exposeTestTags
import io.raylytics.justmyweather.ui.scrollbar
import io.raylytics.justmyweather.ui.theme.buttonColors
import io.raylytics.justmyweather.ui.theme.textButtonColors
import org.jetbrains.compose.resources.stringResource

/**
 * Settings → Advanced → Profiles (just-my-weather-juj.1): saved Customize
 * setups, and switching between them. Deliberately out of the way, as the
 * epic decided: most people keep one setup and never come here.
 *
 * Switching replaces what is showing. When that setup is saved in no
 * profile, the switch asks first and offers to save it, since otherwise it
 * would be gone for good.
 */
@Composable
fun ProfilesScreen(
    state: ProfilesState,
    /** Save what is showing under a name, then switch to the second
     * argument's profile if it is not null. */
    onSaveCurrentAs: (name: String, thenUse: String?) -> Unit,
    onUse: (id: String) -> Unit,
    onRename: (id: String, name: String) -> Unit,
    onDelete: (id: String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Which dialog is open: screen state, kept across rotation. The save
    // dialog's "then switch" target rides along with it.
    var saving by rememberSaveable { mutableStateOf(false) }
    var saveThenUse by rememberSaveable { mutableStateOf<String?>(null) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var switchingTo by rememberSaveable { mutableStateOf<String?>(null) }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(Res.string.profiles_title), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onDone) { Text(stringResource(Res.string.common_done)) }
            }
            val scroll = rememberScrollState()
            Column(modifier = Modifier.scrollbar(scroll, gutter = 10.dp).verticalScroll(scroll)) {
                Text(
                    text = stringResource(Res.string.profiles_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
                )
                if (state.profiles.isEmpty()) {
                    Text(
                        text = stringResource(Res.string.profiles_none),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
                state.profiles.forEach { profile ->
                    ProfileRow(
                        profile = profile,
                        showing = profile.id in state.showingIds,
                        onUse = {
                            // Saved somewhere already: nothing to lose.
                            if (state.showingIsSaved) onUse(profile.id) else switchingTo = profile.id
                        },
                        onEdit = { editingId = profile.id },
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                }
                Button(
                    onClick = {
                        saveThenUse = null
                        saving = true
                    },
                    colors = buttonColors(),
                    modifier = Modifier.padding(top = 16.dp).testTag("saveCurrentProfile"),
                ) { Text(stringResource(Res.string.profiles_save_current)) }
                if (state.profiles.size >= CustomizeProfiles.MAX) {
                    Text(
                        text = stringResource(Res.string.profiles_full, CustomizeProfiles.MAX),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }

    if (saving) {
        SaveDialog(
            profiles = state.profiles,
            switchingTo = state.profiles.firstOrNull { it.id == saveThenUse },
            onSave = { name ->
                onSaveCurrentAs(name, saveThenUse)
                saving = false
                saveThenUse = null
            },
            onDismiss = {
                saving = false
                saveThenUse = null
            },
        )
    }
    state.profiles.firstOrNull { it.id == editingId }?.let { profile ->
        EditDialog(
            profile = profile,
            profiles = state.profiles,
            onRename = { name ->
                onRename(profile.id, name)
                editingId = null
            },
            onDelete = {
                onDelete(profile.id)
                editingId = null
            },
            onDismiss = { editingId = null },
        )
    }
    state.profiles.firstOrNull { it.id == switchingTo }?.let { target ->
        SwitchDialog(
            target = target,
            onSaveFirst = {
                switchingTo = null
                saveThenUse = target.id
                saving = true
            },
            onSwitch = {
                onUse(target.id)
                switchingTo = null
            },
            onDismiss = { switchingTo = null },
        )
    }
}

@Composable
private fun ProfileRow(
    profile: CustomizeProfile,
    showing: Boolean,
    onUse: () -> Unit,
    onEdit: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(profile.name, style = MaterialTheme.typography.bodyLarge)
            if (showing) {
                Text(
                    text = stringResource(Res.string.profiles_showing_now),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("profileShowing"),
                )
            }
        }
        // Using the profile already showing would change nothing.
        if (!showing) {
            TextButton(onClick = onUse, modifier = Modifier.testTag("useProfile")) {
                Text(stringResource(Res.string.profiles_use))
            }
        }
        TextButton(onClick = onEdit, modifier = Modifier.testTag("editProfile")) {
            Text(stringResource(Res.string.profiles_edit))
        }
    }
}

/** "Save current as": a name, and what saving it will do. A name in use
 * replaces that profile (said before the tap); a full list takes only such
 * a replacement. On the way to [switchingTo] ("Save it first"), that
 * profile's own name is refused: replacing it with what is showing would
 * lose the very setup being switched to, and then switch to nothing. */
@Composable
private fun SaveDialog(
    profiles: List<CustomizeProfile>,
    switchingTo: CustomizeProfile?,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    val holder = CustomizeProfiles.named(profiles, name)
    val full = holder == null && profiles.size >= CustomizeProfiles.MAX
    val isTarget = holder != null && holder.id == switchingTo?.id
    val canSave = CustomizeProfiles.cleanName(name).isNotEmpty() && !full && !isTarget
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.profiles_save_title)) },
        text = {
            // A dialog is its own window: testTags need exposing again here
            // (see the quiet-hours dialog in AlertsScreen).
            Column(
                modifier = Modifier.dismissKeyboardOnTap().exposeTestTags(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NameField(name, onChange = { name = it })
                when {
                    full ->
                        Text(
                            text = stringResource(Res.string.profiles_full, CustomizeProfiles.MAX),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    isTarget ->
                        Text(
                            text = stringResource(Res.string.profiles_name_is_target),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    holder != null ->
                        Text(
                            text = stringResource(Res.string.profiles_replaces_named, holder.name),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name) },
                enabled = canSave,
                colors = textButtonColors(),
                modifier = Modifier.exposeTestTags().testTag("confirmSaveProfile"),
            ) {
                Text(stringResource(if (holder != null) Res.string.profiles_replace else Res.string.common_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.common_cancel)) } },
    )
}

/** Rename a profile, or delete it (asked once more, inside the dialog). */
@Composable
private fun EditDialog(
    profile: CustomizeProfile,
    profiles: List<CustomizeProfile>,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(profile.id) { mutableStateOf(profile.name) }
    var confirmingDelete by rememberSaveable(profile.id) { mutableStateOf(false) }
    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(Res.string.profiles_delete_title, profile.name)) },
            text = { Text(stringResource(Res.string.profiles_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(Res.string.profiles_delete)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.common_cancel)) } },
        )
        return
    }
    val holder = CustomizeProfiles.named(profiles, name)
    val taken = holder != null && holder.id != profile.id
    val canRename = CustomizeProfiles.cleanName(name).isNotEmpty() && !taken
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.profiles_edit_title)) },
        text = {
            Column(
                modifier = Modifier.dismissKeyboardOnTap().exposeTestTags(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                NameField(name, onChange = { name = it })
                if (taken) {
                    Text(
                        text = stringResource(Res.string.profiles_name_taken),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextButton(
                    onClick = { confirmingDelete = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("deleteProfile"),
                ) { Text(stringResource(Res.string.profiles_delete)) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onRename(name) },
                enabled = canRename,
                colors = textButtonColors(),
            ) { Text(stringResource(Res.string.profiles_rename)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.common_cancel)) } },
    )
}

/** Switching away from a setup no profile holds: say so, and offer to keep it. */
@Composable
private fun SwitchDialog(
    target: CustomizeProfile,
    onSaveFirst: () -> Unit,
    onSwitch: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.profiles_switch_title, target.name)) },
        text = { Text(stringResource(Res.string.profiles_switch_body)) },
        confirmButton = {
            Row {
                TextButton(onClick = onSaveFirst) { Text(stringResource(Res.string.profiles_save_first)) }
                TextButton(onClick = onSwitch) { Text(stringResource(Res.string.profiles_switch)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.common_cancel)) } },
    )
}

@Composable
private fun NameField(
    name: String,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = name,
        onValueChange = { if (it.length <= CustomizeProfiles.MAX_NAME_LENGTH) onChange(it) },
        label = { Text(stringResource(Res.string.profiles_name)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("profileName"),
    )
}
