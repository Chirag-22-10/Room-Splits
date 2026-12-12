package com.roomsplits.app.ui.screens.activity

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.ActivityRepository
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.app.ui.screens.groups.LoadError
import com.roomsplits.shared.model.Activity
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.launch

data class ActivityState(
    val items: List<Activity> = emptyList(),
    val myUserId: String? = null,
    /** True until the cache has been read once. */
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    /** Set when loading failed and nothing is saved on this device. */
    val loadError: LoadError? = null,
)

sealed interface ActivityIntent {
    data object Refresh : ActivityIntent

    /** The end of the list is in view. */
    data object LoadMore : ActivityIntent
}

sealed interface ActivityEffect {
    data class ShowMessage(val message: String) : ActivityEffect
}

class ActivityViewModel(private val activity: ActivityRepository, auth: AuthRepository) :
    MviViewModel<ActivityState, ActivityIntent, ActivityEffect>(ActivityState(myUserId = auth.currentUser?.id)) {
    init {
        viewModelScope.launch {
            activity.observeFeed().collect { setState { copy(items = it, loading = false) } }
        }
        refresh(userInitiated = false)
    }

    override fun onIntent(intent: ActivityIntent) = when (intent) {
        ActivityIntent.Refresh -> refresh(userInitiated = true)
        ActivityIntent.LoadMore -> loadMore()
    }

    private fun refresh(userInitiated: Boolean) {
        if (currentState.refreshing) return
        setState { copy(refreshing = userInitiated) }
        viewModelScope.launch {
            val result = activity.refresh()
            setState {
                val failure = (result as? AppResult.Failure)?.error
                copy(
                    refreshing = false,
                    hasMore = activity.hasMore,
                    loadError = failure?.takeIf {
                        items.isEmpty()
                    }?.let { LoadError(it.message, it is AppError.Network) },
                )
            }
            if (result is AppResult.Failure && userInitiated && currentState.items.isNotEmpty()) {
                val offline = result.error is AppError.Network
                val message = if (offline) "You're offline. Showing saved activity." else result.error.message
                sendEffect(ActivityEffect.ShowMessage(message))
            }
        }
    }

    private fun loadMore() {
        val state = currentState
        if (state.loadingMore || state.refreshing || !state.hasMore) return
        setState { copy(loadingMore = true) }
        viewModelScope.launch {
            val result = activity.loadMore()
            setState { copy(loadingMore = false, hasMore = activity.hasMore) }
            if (result is AppResult.Failure) sendEffect(ActivityEffect.ShowMessage(result.error.message))
        }
    }
}
