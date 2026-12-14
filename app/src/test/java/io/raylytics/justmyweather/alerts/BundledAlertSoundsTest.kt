package io.raylytics.justmyweather.alerts

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * A bundled alert sound lives in three places that nothing compiles together,
 * and missing any one of them ships an alert that does not play its sound:
 *
 * - the file itself, in res/raw under the name [AlertSound.file] gives it;
 * - a `tools:keep` entry in res/raw/keep.xml. The sound is reached only by
 *   name, through a notification channel's address, so release resource
 *   shrinking sees nothing using it and removes it (seen 2026-12-12: a
 *   release build without the entry had no chime in it at all, while every
 *   debug build and unit test passed);
 * - a resources entry in iosApp/project.yml, which is how the same file gets
 *   into the iPhone app's bundle.
 *
 * So adding a sound to [AlertSound] fails here until all three are done.
 */
class BundledAlertSoundsTest {
    private val bundled = AlertSound.entries.mapNotNull { it.file }

    // Gradle runs unit tests from the module directory.
    private val raw = File("src/main/res/raw")

    @Test
    fun `there is a bundled sound to check`() {
        assertTrue(bundled.isNotEmpty())
    }

    @Test
    fun `every bundled sound's file is in res raw, named as Android resources must be`() {
        bundled.forEach { file ->
            assertTrue(File(raw, file).isFile, "$file is not in ${raw.path}")
            val name = file.substringBeforeLast('.')
            assertTrue(Regex("[a-z][a-z0-9_]*").matches(name), "$name is not a valid resource name")
        }
    }

    @Test
    fun `every bundled sound is kept through release resource shrinking`() {
        val keep = File(raw, "keep.xml").readText()
        bundled.forEach { file ->
            val entry = "@raw/${file.substringBeforeLast('.')}"
            val kept = Regex("""tools:keep="[^"]*${Regex.escape(entry)}[",]""")
            assertTrue(kept.containsMatchIn(keep), "$entry is not in keep.xml")
        }
    }

    @Test
    fun `every bundled sound is in the iPhone app's bundle`() {
        val project = File("../iosApp/project.yml").readText()
        bundled.forEach { file ->
            val entry = "- path: ../app/src/main/res/raw/$file"
            assertTrue(entry in project, "$file is not a resource in iosApp/project.yml")
        }
    }
}
