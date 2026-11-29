package com.roomsplits.app.ui.screens.groups

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.launch

enum class GroupTab(val label: String) { Expenses("Expenses"), Balances("Balances"), Members("Members") }

data class GroupDetailState(
    val groupId: String,
    val group: Group? = null,
    val currentUserId: String? = null,
    /** Set when the group was deleted or we were removed from it. */
    val unavailable: Boolean = false,
    /** Set when nothing is cached and the server couldn't be reached. */
    val loadError: String? = null,
    val refreshing: Boolean = false,
    val tab: GroupTab = GroupTab.Expenses,
)

sealed interface GroupDetailIntent {
    data class SelectTab(val tab: GroupTab) : GroupDetailIntent

    data object Refresh : GroupDetailIntent
}

sealed interface GroupDetailEffect {
    data class ShowMessage(val message: String) : GroupDetailEffect
}

class GroupDetailViewModel(groupId: String, private val groups: GroupRepository, auth: AuthRepository) :
    MviViewModel<GroupDetailState, GroupDetailIntent, GroupDetailEffect>(
        GroupDetailState(groupId = groupId, currentUserId = auth.currentUser?.id),
    ) {
    init {
        viewModelScope.launch {
            groups.observeGroup(groupId).collect { group ->
                if (group != null) setState { copy(group = group, loadError = null) }
            }
        }
        refresh(userInitiated = false)
    }

    override fun onIntent(intent: GroupDetailIntent) = when (intent) {
        is GroupDetailIntent.SelectTab -> setState { copy(tab = intent.tab) }
        GroupDetailIntent.Refresh -> refresh(userInitiated = true)
    }

    private fun refresh(userInitiated: Boolean) {
        if (currentState.refreshing) return
        setState { copy(refreshing = true, loadError = null) }
        viewModelScope.launch {
            val error = (groups.refreshGroup(currentState.groupId) as? AppResult.Failure)?.error
            // One state update, so observers never see "finished" without the outcome.
            setState {
                when {
                    error == null -> copy(refreshing = false)
                    error is AppError.NotFound -> copy(refreshing = false, unavailable = true, group = null)
                    group == null -> copy(refreshing = false, loadError = error.message)
                    else -> copy(refreshing = false)
                }
            }
            if (error != null && error !is AppError.NotFound && userInitiated && currentState.group != null) {
                sendEffect(GroupDetailEffect.ShowMessage(error.message))
            }
        }
    }
}
