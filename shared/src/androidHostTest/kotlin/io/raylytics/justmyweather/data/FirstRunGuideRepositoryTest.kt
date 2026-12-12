package io.raylytics.justmyweather.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class FirstRunGuideRepositoryTest {
    private fun store(file: File) = PreferenceDataStoreFactory.createWithPath(produceFile = { file.toOkioPath() })

    @Test
    fun `a fresh install shows the guide until it is dismissed`(
        @TempDir dir: File,
    ) = runTest {
        val repo = FirstRunGuideRepository(store(File(dir, "settings.preferences_pb")))
        assertTrue(repo.pending())
        // Not dismissed yet: a relaunch still shows it.
        assertTrue(repo.pending())
        repo.markSeen()
        assertFalse(repo.pending())
    }

    @Test
    fun `once shown it keeps showing until dismissed, even after the first fetch's caches land`(
        @TempDir dir: File,
    ) = runTest {
        val dataStore = store(File(dir, "settings.preferences_pb"))
        val repo = FirstRunGuideRepository(dataStore)
        assertTrue(repo.pending())
        // The glance's first fetch writes its caches, which are earlier-app keys:
        // the install now looks like an update to EarlierAppData.
        dataStore.edit {
            it[stringPreferencesKey("last_snapshot")] = "{}"
            it[stringPreferencesKey("point_cache")] = "{}"
        }
        // A rotation, a dark-mode switch or a relaunch before dismissal re-asks:
        // it must still show.
        assertTrue(repo.pending())
        repo.markSeen()
        assertFalse(repo.pending())
    }

    @Test
    fun `an update over an old settings file never shows the guide, and records it seen`(
        @TempDir dir: File,
    ) = runTest {
        // A real settings file from the shipped app (PreferencesCompatibilityTest).
        val file = File(dir, "settings.preferences_pb")
        file.writeBytes(checkNotNull(javaClass.getResourceAsStream("/prefs/01-customize.preferences_pb")).readBytes())
        val dataStore = store(file)
        val repo = FirstRunGuideRepository(dataStore)
        assertFalse(repo.pending())
        // Recorded silently, so a later launch can never make it appear.
        assertTrue(dataStore.data.first()[booleanPreferencesKey("first_run_guide_seen")] == true)
    }

    @Test
    fun `a fresh install's own first writes do not count as an earlier app`(
        @TempDir dir: File,
    ) = runTest {
        val dataStore = store(File(dir, "settings.preferences_pb"))
        // The region's clues are written in a fresh install's first second.
        dataStore.edit { it[stringPreferencesKey("region_clues")] = "{}" }
        assertTrue(FirstRunGuideRepository(dataStore).pending())
    }
}
