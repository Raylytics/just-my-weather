package io.raylytics.justmyweather.ui.profiles

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import io.raylytics.justmyweather.data.ProfilesRepository
import io.raylytics.justmyweather.data.ViewConfigRepository
import io.raylytics.justmyweather.profiles.CustomizeProfiles
import io.raylytics.justmyweather.view.ModuleKey
import io.raylytics.justmyweather.view.ViewConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * "Save it first": switching away from a setup that no profile holds offers
 * to save it, and the switch must wait on that save and be skipped if
 * nothing was saved. Either mistake loses the setup the user asked to keep,
 * which is the one thing this path exists to prevent.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfilesViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterEach
    fun tearDown() = Dispatchers.resetMain()

    /** Minimal DataStore<Preferences>, so the real repositories run on the JVM. */
    private class FakePreferencesDataStore : DataStore<Preferences> {
        private val flow = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = flow

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(flow.value).also { flow.value = it }
    }

    private val calm = ViewConfig.DEFAULT
    private val sunny = ViewConfig.DEFAULT.toggle(ModuleKey.Sun)

    private val store = FakePreferencesDataStore()
    private var ids = 0
    private val profiles = ProfilesRepository(store, newId = { "p${++ids}" })
    private val view = ViewConfigRepository(store)

    // Lazy: built inside a test, once the test dispatcher is Main.
    private val vm by lazy { ProfilesViewModel(profiles) }

    @Test
    fun `save it first keeps what was showing, then switches`() =
        runTest(dispatcher) {
            view.save(calm)
            profiles.saveCurrentAs("Calm")
            view.save(sunny) // saved nowhere now

            vm.saveCurrentAs("Sunny", thenUse = "p1")
            advanceUntilIdle()

            val sunnyProfile = profiles.state.first().profiles.single { it.name == "Sunny" }
            assertEquals(sunny, sunnyProfile.view)
            assertEquals(calm, view.config.first())
        }

    @Test
    fun `a save that saved nothing does not switch`() =
        runTest(dispatcher) {
            view.save(calm)
            (1..CustomizeProfiles.MAX).forEach { profiles.saveCurrentAs("P$it") }
            view.save(sunny)

            vm.saveCurrentAs("One too many", thenUse = "p1") // the list is full
            vm.saveCurrentAs("   ", thenUse = "p1") // no name
            advanceUntilIdle()

            assertEquals(sunny, view.config.first())
            assertEquals(CustomizeProfiles.MAX, profiles.state.first().profiles.size)
        }
}
