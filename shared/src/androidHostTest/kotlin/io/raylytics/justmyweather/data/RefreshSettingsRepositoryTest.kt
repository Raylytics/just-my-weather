package io.raylytics.justmyweather.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * "Update every" is a stored user setting, so the rules of the settings gate
 * apply to it: a file that never held it, and a value this build does not
 * offer, both read as a working default, and neither throws.
 */
class RefreshSettingsRepositoryTest {
    private fun store(file: File) = PreferenceDataStoreFactory.createWithPath(produceFile = { file.toOkioPath() })

    @Test
    fun `a settings file from before the setting existed reads as the default`(
        @TempDir dir: File,
    ) = runTest {
        // A real file a shipped build wrote (PreferencesCompatibilityTest).
        val file = File(dir, "settings.preferences_pb")
        val shipped = checkNotNull(javaClass.getResourceAsStream("/prefs/0.4.1-01-customize.preferences_pb"))
        file.writeBytes(shipped.readBytes())
        assertEquals(RefreshInterval.DEFAULT, RefreshSettingsRepository(store(file)).minutes.first())
    }

    @Test
    fun `a choice is kept, and a reopened store still has it`(
        @TempDir dir: File,
    ) = runTest {
        val shared = store(File(dir, "settings.preferences_pb"))
        RefreshSettingsRepository(shared).setMinutes(15)
        assertEquals(15, RefreshSettingsRepository(shared).minutes.first())
    }

    @Test
    fun `a value this build does not offer reads as the default and is never stored`(
        @TempDir dir: File,
    ) = runTest {
        val shared = store(File(dir, "settings.preferences_pb"))
        // As a later build with a longer choice, or a damaged file, would leave it.
        shared.edit { it[intPreferencesKey("refresh_minutes")] = 240 }
        val repo = RefreshSettingsRepository(shared)
        assertEquals(RefreshInterval.DEFAULT, repo.minutes.first())

        repo.setMinutes(7)
        assertEquals(RefreshInterval.DEFAULT, shared.data.first()[intPreferencesKey("refresh_minutes")])
    }

    @Test
    fun `the choices run from a minute to an hour`() {
        assertEquals(listOf(1, 5, 10, 15, 30, 60), RefreshInterval.CHOICES)
        assertEquals(listOf("1m", "5m", "10m", "15m", "30m", "1h"), RefreshInterval.CHOICES.map(RefreshInterval::label))
        assertEquals(true, RefreshInterval.DEFAULT in RefreshInterval.CHOICES)
    }

    @Test
    fun `background work keeps the choice, or a quarter hour when the choice is shorter`() {
        // 15 minutes is WorkManager's floor for periodic work; a Bangle.js
        // discards weather it has held for two hours.
        assertEquals(listOf(15, 15, 15, 15, 30, 60), RefreshInterval.CHOICES.map(RefreshInterval::background))
    }
}
