package com.roomsplits.app.ui.screens.groups

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.launch

data class GroupsState(
    val groups: List<Group> = emptyList(),
    /** True until the cache has been read once, so the empty state never flashes before data. */
    val loading: Boolean = true,
    val refreshing: Boolean = false,
)

sealed interface GroupsIntent {
    data object Refresh : GroupsIntent
}

sealed interface GroupsEffect {
    data class ShowMessage(val message: String) : GroupsEffect
}

class GroupsViewModel(private val groups: GroupRepository) :
    MviViewModel<GroupsState, GroupsIntent, GroupsEffect>(GroupsState()) {
    init {
        viewModelScope.launch {
            groups.observeGroups().collect { list -> setState { copy(groups = list, loading = false) } }
        }
        refresh(userInitiated = false)
    }

    override fun onIntent(intent: GroupsIntent) = when (intent) {
        GroupsIntent.Refresh -> refresh(userInitiated = true)
    }

    private fun refresh(userInitiated: Boolean) {
        if (currentState.refreshing) return
        setState { copy(refreshing = userInitiated) }
        viewModelScope.launch {
            val result = groups.refresh()
            setState { copy(refreshing = false) }
            if (result is AppResult.Failure) {
                val message = if (result.error is AppError.Network) {
                    "You're offline. Showing your saved groups."
                } else {
                    result.error.message
                }
                // Background refreshes stay quiet unless there's nothing cached to show.
                if (userInitiated || currentState.groups.isEmpty()) sendEffect(GroupsEffect.ShowMessage(message))
            }
        }
    }
}
