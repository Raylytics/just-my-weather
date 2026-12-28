package io.raylytics.justmyweather.data

import androidx.datastore.core.CorruptionException
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class UnreadableSettingsTest {
    private val look = stringPreferencesKey("theme_config")

    /** A real settings file from the shipped app (PreferencesCompatibilityTest). */
    private val shipped = checkNotNull(javaClass.getResourceAsStream("/prefs/01-customize.preferences_pb")).readBytes()

    /** What a restore that stops halfway leaves: the first half of that file. */
    private val half = shipped.copyOf(shipped.size / 2)

    private fun store(
        file: File,
        fileSystem: FileSystem = FileSystem.SYSTEM,
    ) = PreferenceDataStoreFactory.createWithPath(
        corruptionHandler = setAsideUnreadable(fileSystem) { file.toOkioPath() },
        produceFile = { file.toOkioPath() },
    )

    private fun setAside(file: File) = File(file.path + ".unreadable")

    @Test
    fun `without a handler half a settings file fails every read`(
        @TempDir dir: File,
    ) = runTest {
        val file = File(dir, "settings.preferences_pb").apply { writeBytes(half) }
        val bare = PreferenceDataStoreFactory.createWithPath(produceFile = { file.toOkioPath() })
        repeat(2) {
            val failure = runCatching { bare.data.first() }.exceptionOrNull()
            assertTrue(failure is CorruptionException, "read $it gave $failure")
        }
    }

    @Test
    fun `half a settings file is set aside and the app starts from empty settings`(
        @TempDir dir: File,
    ) = runTest {
        val file = File(dir, "settings.preferences_pb").apply { writeBytes(half) }
        val settings = store(file)

        assertTrue(settings.data.first().asMap().isEmpty())
        assertArrayEquals(half, setAside(file).readBytes())

        // And it is a working store from here on.
        settings.edit { it[look] = "{}" }
        assertEquals("{}", settings.data.first()[look])
        assertArrayEquals(half, setAside(file).readBytes())
    }

    @Test
    fun `a second unreadable file replaces the one set aside before`(
        @TempDir dir: File,
    ) = runTest {
        val file = File(dir, "settings.preferences_pb").apply { writeText("not a settings file") }
        setAside(file).writeBytes(half)

        assertTrue(store(file).data.first().asMap().isEmpty())
        assertEquals("not a settings file", setAside(file).readText())
    }

    @Test
    fun `a file that cannot be moved still gives way to empty settings`(
        @TempDir dir: File,
    ) = runTest {
        val file = File(dir, "settings.preferences_pb").apply { writeBytes(half) }
        val noMoves =
            object : ForwardingFileSystem(SYSTEM) {
                override fun atomicMove(
                    source: Path,
                    target: Path,
                ): Unit = throw IOException("no room")
            }
        val settings = store(file, noMoves)

        assertTrue(settings.data.first().asMap().isEmpty())
        assertFalse(setAside(file).exists())
        settings.edit { it[look] = "{}" }
        assertEquals("{}", settings.data.first()[look])
    }

    @Test
    fun `a settings file a shipped build wrote is read and left alone`(
        @TempDir dir: File,
    ) = runTest {
        val file = File(dir, "settings.preferences_pb").apply { writeBytes(shipped) }

        assertFalse(store(file).data.first().asMap().isEmpty())
        assertArrayEquals(shipped, file.readBytes())
        assertFalse(setAside(file).exists())
    }
}
