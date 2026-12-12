package com.roomsplits.app.ui.screens.groups

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.RatesRepository
import com.roomsplits.app.domain.GetOverallBalances
import com.roomsplits.app.domain.RefreshEverything
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.balance.OverallBalances
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.launch

data class GroupsState(
    val groups: List<Group> = emptyList(),
    /** Per currency: what others owe you in total (positive amounts). */
    val owedToYou: Map<String, Long> = emptyMap(),
    /** Per currency: what you owe in total (negative amounts). */
    val youOwe: Map<String, Long> = emptyMap(),
    /** With amounts in several currencies: your overall position, roughly, in your default currency. */
    val approxNet: Long? = null,
    val homeCurrency: String = "INR",
    /** Your balance in each group, per currency; positive means you're owed. */
    val groupBalances: Map<String, Map<String, Long>> = emptyMap(),
    /** True until the cache has been read once, so the empty state never flashes before data. */
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    /** Set when loading failed and there's nothing saved to show. */
    val loadError: LoadError? = null,
)

/** Why a screen has nothing to show; [offline] picks friendlier wording. */
data class LoadError(val message: String, val offline: Boolean)

sealed interface GroupsIntent {
    data object Refresh : GroupsIntent
}

sealed interface GroupsEffect {
    data class ShowMessage(val message: String) : GroupsEffect
}

class GroupsViewModel(
    private val groups: GroupRepository,
    private val refreshEverything: RefreshEverything,
    overallBalances: GetOverallBalances,
    private val rates: RatesRepository,
    private val auth: AuthRepository,
) : MviViewModel<GroupsState, GroupsIntent, GroupsEffect>(GroupsState()) {
    init {
        viewModelScope.launch {
            // 1:1 groups live under Friends; their balances still count in the totals below.
            groups.observeGroups().collect { list ->
                setState { copy(groups = list.filterNot { it.isDirect }, loading = false) }
            }
        }
        viewModelScope.launch {
            overallBalances().collect { friends ->
                val (owed, owe) = OverallBalances.totals(friends)
                val perGroup = mutableMapOf<String, MutableMap<String, Long>>()
                friends.forEach { friend ->
                    friend.byGroup.forEach { (groupId, amounts) ->
                        val mine = perGroup.getOrPut(groupId) { mutableMapOf() }
                        amounts.forEach { (currency, amount) -> mine[currency] = (mine[currency] ?: 0) + amount }
                    }
                }
                setState { copy(owedToYou = owed, youOwe = owe, groupBalances = perGroup) }
                val home = auth.currentUser?.defaultCurrency ?: "INR"
                val net = (owed.keys + owe.keys).associateWith { (owed[it] ?: 0) + (owe[it] ?: 0) }
                val mixed = net.keys.size > 1 || (net.isNotEmpty() && net.keys.single() != home)
                val approx = if (mixed) rates.rates(home)?.total(net, home) else null
                setState { copy(approxNet = approx, homeCurrency = home) }
            }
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
            val result = refreshEverything()
            setState {
                val failure = (result as? AppResult.Failure)?.error
                copy(
                    refreshing = false,
                    loadError = failure?.takeIf {
                        groups.isEmpty()
                    }?.let { LoadError(it.message, it is AppError.Network) },
                )
            }
            if (result is AppResult.Failure) {
                val message = if (result.error is AppError.Network) {
                    "You're offline. Showing your saved groups."
                } else {
                    result.error.message
                }
                // With nothing cached the error state explains it; otherwise only a pull-to-refresh says so.
                if (userInitiated && currentState.groups.isNotEmpty()) sendEffect(GroupsEffect.ShowMessage(message))
            }
        }
    }
}
