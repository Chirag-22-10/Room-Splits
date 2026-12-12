package com.roomsplits.app.ui.screens.friends

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.domain.Friend
import com.roomsplits.app.domain.GetFriends
import com.roomsplits.app.domain.RefreshEverything
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.launch

data class FriendsState(
    val friends: List<Friend> = emptyList(),
    val loading: Boolean = true,
    val refreshing: Boolean = false,
)

sealed interface FriendsIntent {
    data object Refresh : FriendsIntent
}

sealed interface FriendsEffect {
    data class ShowMessage(val message: String) : FriendsEffect
}

class FriendsViewModel(private val refreshEverything: RefreshEverything, getFriends: GetFriends) :
    MviViewModel<FriendsState, FriendsIntent, FriendsEffect>(FriendsState()) {
    init {
        viewModelScope.launch { getFriends().collect { setState { copy(friends = it, loading = false) } } }
        refresh(userInitiated = false)
    }

    override fun onIntent(intent: FriendsIntent) = when (intent) {
        FriendsIntent.Refresh -> refresh(userInitiated = true)
    }

    private fun refresh(userInitiated: Boolean) {
        if (currentState.refreshing) return
        setState { copy(refreshing = userInitiated) }
        viewModelScope.launch {
            val result = refreshEverything()
            setState { copy(refreshing = false) }
            if (result is AppResult.Failure &&
                userInitiated
            ) {
                sendEffect(FriendsEffect.ShowMessage(result.error.message))
            }
        }
    }
}
