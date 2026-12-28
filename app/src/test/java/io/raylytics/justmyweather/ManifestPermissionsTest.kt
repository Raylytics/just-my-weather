package io.raylytics.justmyweather

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.util.Properties

/**
 * A library can take a permission away from the whole app: Google's ad SDK
 * removes RECEIVE_BOOT_COMPLETED, which WorkManager needs to put alerts,
 * widgets and the Gadgetbridge hand-off back on their schedules after a
 * reboot. Nothing fails when that happens; alerts just stop. So this reads
 * the manifest after every library has been merged into it.
 */
class ManifestPermissionsTest {
    @Test
    fun `the merged manifest keeps the permissions background work needs`() {
        val config =
            Properties().apply {
                val stream = ManifestPermissionsTest::class.java.getResourceAsStream(TEST_CONFIG)
                load(checkNotNull(stream) { "no $TEST_CONFIG: is isIncludeAndroidResources still on?" })
            }
        val merged = File(config.getProperty("android_merged_manifest")).readText()
        for (permission in listOf("RECEIVE_BOOT_COMPLETED", "WAKE_LOCK", "ACCESS_NETWORK_STATE")) {
            assertTrue("\"android.permission.$permission\"" in merged, "$permission is gone from the merged manifest")
        }
    }

    private companion object {
        const val TEST_CONFIG = "/com/android/tools/test_config.properties"
    }
}
