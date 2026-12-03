package io.raylytics.justmyweather.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.time.Instant

/**
 * The hand-off's stored state. Both values are user-visible (the switch, and
 * the "Last sent" line under it), so the settings gate's rules apply: a file
 * that never held them reads as a working default.
 */
class GadgetbridgeSettingsRepositoryTest {
    private fun store(file: File) = PreferenceDataStoreFactory.createWithPath(produceFile = { file.toOkioPath() })

    @Test
    fun `a settings file from a shipped build reads as off, with nothing sent`(
        @TempDir dir: File,
    ) = runTest {
        // A real file a shipped build wrote (PreferencesCompatibilityTest).
        val file = File(dir, "settings.preferences_pb")
        val shipped = checkNotNull(javaClass.getResourceAsStream("/prefs/0.4.1-01-customize.preferences_pb"))
        file.writeBytes(shipped.readBytes())
        val repo = GadgetbridgeSettingsRepository(store(file))
        assertEquals(false, repo.enabled.first())
        assertNull(repo.lastSent.first())
        assertNull(repo.lastReading())
    }

    @Test
    fun `the last hand-off is kept to the second, and leaves the switch alone`(
        @TempDir dir: File,
    ) = runTest {
        val shared = store(File(dir, "settings.preferences_pb"))
        val repo = GadgetbridgeSettingsRepository(shared)
        repo.setEnabled(true)
        repo.recordSent(Instant.parse("2026-12-03T14:41:07.900Z"))
        // A second repository on the same store: what a later process reads.
        val later = GadgetbridgeSettingsRepository(shared)
        assertEquals(Instant.parse("2026-12-03T14:41:07Z"), later.lastSent.first())
        assertEquals(true, later.enabled.first())
    }

    @Test
    fun `the reading sent is kept with its time, and forgotten when the switch is turned on`(
        @TempDir dir: File,
    ) = runTest {
        val shared = store(File(dir, "settings.preferences_pb"))
        val repo = GadgetbridgeSettingsRepository(shared)
        repo.setEnabled(true)
        val reading = SentReading(Instant.parse("2026-12-03T14:53:00Z"), "Plano, TX")
        repo.recordSent(Instant.parse("2026-12-03T15:00:00Z"), reading)
        assertEquals(reading, GadgetbridgeSettingsRepository(shared).lastReading())

        // Off and on again sends at once: the watch may have been reset in
        // between. "Last sent" still says when the last one went.
        repo.setEnabled(false)
        assertEquals(reading, repo.lastReading())
        repo.setEnabled(true)
        assertNull(repo.lastReading())
        assertEquals(Instant.parse("2026-12-03T15:00:00Z"), repo.lastSent.first())
    }
}
