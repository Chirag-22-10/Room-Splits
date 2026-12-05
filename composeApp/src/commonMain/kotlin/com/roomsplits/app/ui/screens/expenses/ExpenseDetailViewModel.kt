package com.roomsplits.app.ui.screens.expenses

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.LocalExpense
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.launch

data class ExpenseDetailState(
    val expense: LocalExpense? = null,
    val group: Group? = null,
    val currentUserId: String? = null,
    val deleting: Boolean = false,
) {
    val myMemberId: String? get() = currentUserId?.let { group?.memberFor(it)?.id }

    /** Name of whoever added it; "you" for the signed-in user. */
    val addedBy: String?
        get() {
            val userId = expense?.expense?.createdBy ?: return null
            if (userId == currentUserId) return "you"
            return group?.memberFor(userId)?.name
        }
}

sealed interface ExpenseDetailIntent {
    data object Delete : ExpenseDetailIntent
}

sealed interface ExpenseDetailEffect {
    /** Deleted: close and offer an undo for [expense]. */
    data class Deleted(val expense: Expense) : ExpenseDetailEffect

    data class ShowMessage(val message: String) : ExpenseDetailEffect

    /** The expense disappeared (deleted on another device): nothing to show. */
    data object Gone : ExpenseDetailEffect
}

class ExpenseDetailViewModel(
    groupId: String,
    expenseId: String,
    groups: GroupRepository,
    private val expenses: ExpenseRepository,
    auth: AuthRepository,
) : MviViewModel<ExpenseDetailState, ExpenseDetailIntent, ExpenseDetailEffect>(
    ExpenseDetailState(currentUserId = auth.currentUser?.id),
) {
    init {
        viewModelScope.launch {
            groups.observeGroup(groupId).collect { setState { copy(group = it) } }
        }
        viewModelScope.launch {
            expenses.observeExpense(expenseId).collect { local ->
                when {
                    local != null -> setState { copy(expense = local) }

                    // Our own delete closes the screen through Deleted instead.
                    !currentState.deleting -> sendEffect(ExpenseDetailEffect.Gone)
                }
            }
        }
    }

    override fun onIntent(intent: ExpenseDetailIntent) = when (intent) {
        ExpenseDetailIntent.Delete -> delete()
    }

    private fun delete() {
        val local = currentState.expense ?: return
        if (currentState.deleting) return
        setState { copy(deleting = true) }
        viewModelScope.launch {
            when (val result = expenses.delete(local)) {
                is AppResult.Success -> sendEffect(ExpenseDetailEffect.Deleted(result.value))

                is AppResult.Failure -> {
                    setState { copy(deleting = false) }
                    sendEffect(ExpenseDetailEffect.ShowMessage(result.error.message))
                }
            }
        }
    }
}
