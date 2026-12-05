package com.roomsplits.app.ui.screens.groups

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.SettlementRepository
import com.roomsplits.app.domain.GetOverallBalances
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.balance.OverallBalances
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

data class GroupsState(
    val groups: List<Group> = emptyList(),
    /** Per currency: what others owe you in total (positive amounts). */
    val owedToYou: Map<String, Long> = emptyMap(),
    /** Per currency: what you owe in total (negative amounts). */
    val youOwe: Map<String, Long> = emptyMap(),
    /** Your balance in each group, per currency; positive means you're owed. */
    val groupBalances: Map<String, Map<String, Long>> = emptyMap(),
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

class GroupsViewModel(
    private val groups: GroupRepository,
    private val expenses: ExpenseRepository,
    private val settlements: SettlementRepository,
    overallBalances: GetOverallBalances,
) : MviViewModel<GroupsState, GroupsIntent, GroupsEffect>(GroupsState()) {
    init {
        viewModelScope.launch {
            groups.observeGroups().collect { list -> setState { copy(groups = list, loading = false) } }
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
            val result = groups.refresh()
            // Balances on this screen need every group's expenses, not just the ones opened so far.
            if (result is AppResult.Success) {
                coroutineScope {
                    result.value.flatMap {
                        listOf(async { expenses.refresh(it.id) }, async { settlements.refresh(it.id) })
                    }
                        .awaitAll()
                }
            }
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
