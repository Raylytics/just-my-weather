package io.raylytics.justmyweather.ui.profiles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.raylytics.justmyweather.data.ProfilesRepository
import io.raylytics.justmyweather.data.ProfilesState
import io.raylytics.justmyweather.profiles.SaveResult
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Settings → Advanced → Profiles. A thin shell over [ProfilesRepository]:
 * the rules (names, the cap, replace-on-same-name) are CustomizeProfiles',
 * and the screen asks them before it offers a button, so nothing here has
 * to report a refusal back.
 */
class ProfilesViewModel(
    private val repository: ProfilesRepository,
) : ViewModel() {
    val state: StateFlow<ProfilesState> =
        repository.state.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfilesState())

    /** Save what is showing as [name]; then, if [thenUse] is given, switch
     * to that profile (the "Save it first" path of a switch). The switch
     * waits on the save and is skipped if nothing was saved: switching then
     * would lose the very setup the user asked to keep. */
    fun saveCurrentAs(
        name: String,
        thenUse: String? = null,
    ) {
        viewModelScope.launch {
            val saved = repository.saveCurrentAs(name)
            if (thenUse != null && (saved == SaveResult.SAVED || saved == SaveResult.REPLACED)) {
                repository.use(thenUse)
            }
        }
    }

    fun use(id: String) {
        viewModelScope.launch { repository.use(id) }
    }

    fun rename(
        id: String,
        name: String,
    ) {
        viewModelScope.launch { repository.rename(id, name) }
    }

    fun delete(id: String) {
        viewModelScope.launch { repository.delete(id) }
    }
}
