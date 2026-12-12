package com.roomsplits.app.ui.screens.groups

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.LocalExpense
import com.roomsplits.app.data.repository.RatesRepository
import com.roomsplits.app.data.repository.SettlementRepository
import com.roomsplits.app.domain.GetGroupBalances
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.app.ui.screens.expenses.DateRange
import com.roomsplits.app.ui.screens.expenses.ExpenseFilters
import com.roomsplits.shared.api.GroupInvite
import com.roomsplits.shared.balance.GroupBalances
import com.roomsplits.shared.export.GroupCsv
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseCategory
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.MemberRole
import com.roomsplits.shared.model.Settlement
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
    /** Non-null while asking to confirm a removal. */
    val confirmRemove: Member? = null,
    val removing: Boolean = false,
    /** Non-null while the invite dialog is open. */
    val invite: InviteDialog? = null,
    /** Leave or delete, waiting for confirmation. */
    val confirmGroupAction: GroupAction? = null,
    val groupActionInProgress: Boolean = false,
    val expenses: List<LocalExpense> = emptyList(),
    val balances: GroupBalances = GroupBalances.Empty,
    val settlements: List<Settlement> = emptyList(),
    /** A payment waiting for delete confirmation. */
    val confirmDeleteSettlement: Settlement? = null,
    /** Search text and filters for the Expenses tab. */
    val filters: ExpenseFilters = ExpenseFilters(),
    val showFilters: Boolean = false,
    /** With balances in several currencies: yours, roughly, in the group's currency. */
    val approxTotal: Long? = null,
) {
    /** The signed-in user's member id in this group. */
    val myMemberId: String? get() = currentUserId?.let { group?.memberFor(it)?.id }

    val isOwner: Boolean get() = group?.members?.any { it.userId == currentUserId && it.role == MemberRole.OWNER } ==
        true
}

enum class GroupAction { Leave, Delete }

data class InviteDialog(val invite: GroupInvite? = null, val error: String? = null)

sealed interface GroupDetailIntent {
    data class SelectTab(val tab: GroupTab) : GroupDetailIntent

    data object Refresh : GroupDetailIntent

    data class AskRemoveMember(val member: Member) : GroupDetailIntent

    data object ConfirmRemoveMember : GroupDetailIntent

    data object DismissRemoveMember : GroupDetailIntent

    data object OpenInvite : GroupDetailIntent

    data object DismissInvite : GroupDetailIntent

    data class AskGroupAction(val action: GroupAction) : GroupDetailIntent

    data object ConfirmGroupAction : GroupDetailIntent

    data object DismissGroupAction : GroupDetailIntent

    data class SearchChanged(val query: String) : GroupDetailIntent

    data class CategoryFilterToggled(val category: ExpenseCategory) : GroupDetailIntent

    data class MemberFilterChanged(val memberId: String?) : GroupDetailIntent

    data class DateFilterChanged(val range: DateRange?) : GroupDetailIntent

    data object ClearFilters : GroupDetailIntent

    data class FilterSheetShown(val shown: Boolean) : GroupDetailIntent

    /** Fetch the PDF summary and hand it to the platform to save or share. */
    data object ExportPdf : GroupDetailIntent

    data class AskDeleteSettlement(val settlement: Settlement) : GroupDetailIntent

    data object ConfirmDeleteSettlement : GroupDetailIntent

    data object DismissDeleteSettlement : GroupDetailIntent

    /** Undo of a delete made on the expense screen. */
    data class RestoreExpense(val expense: Expense) : GroupDetailIntent
}

sealed interface GroupDetailEffect {
    data class ShowMessage(val message: String) : GroupDetailEffect

    /** We left or deleted the group: close the screen. */
    data object Closed : GroupDetailEffect

    /** A file to save or share, e.g. the PDF summary. */
    class ExportFile(val name: String, val mimeType: String, val bytes: ByteArray) : GroupDetailEffect
}

class GroupDetailViewModel(
    groupId: String,
    private val groups: GroupRepository,
    private val expenses: ExpenseRepository,
    auth: AuthRepository,
    groupBalances: GetGroupBalances,
    private val settlements: SettlementRepository,
    private val rates: RatesRepository,
) : MviViewModel<GroupDetailState, GroupDetailIntent, GroupDetailEffect>(
    GroupDetailState(groupId = groupId, currentUserId = auth.currentUser?.id),
) {
    init {
        viewModelScope.launch {
            groups.observeGroup(groupId).collect { group ->
                if (group != null) setState { copy(group = group, loadError = null) }
            }
        }
        viewModelScope.launch {
            expenses.observeGroupExpenses(groupId).collect { setState { copy(expenses = it) } }
        }
        viewModelScope.launch {
            groupBalances(groupId).collect { balances ->
                setState { copy(balances = balances) }
                val group = currentState.group ?: return@collect
                val mine = currentState.myMemberId?.let(balances::netsFor).orEmpty()
                // Only worth a rate lookup when there's more than one currency to add up.
                val approx = if (mine.size > 1) rates.rates(group.currency)?.total(mine, group.currency) else null
                setState { copy(approxTotal = approx) }
            }
        }
        viewModelScope.launch {
            settlements.observeGroupSettlements(groupId).collect { setState { copy(settlements = it) } }
        }
        refresh(userInitiated = false)
    }

    override fun onIntent(intent: GroupDetailIntent) = when (intent) {
        is GroupDetailIntent.SelectTab -> setState { copy(tab = intent.tab) }

        GroupDetailIntent.Refresh -> refresh(userInitiated = true)

        is GroupDetailIntent.AskRemoveMember -> setState { copy(confirmRemove = intent.member) }

        GroupDetailIntent.ConfirmRemoveMember -> removeMember()

        GroupDetailIntent.DismissRemoveMember -> setState { if (removing) this else copy(confirmRemove = null) }

        GroupDetailIntent.OpenInvite -> openInvite()

        GroupDetailIntent.DismissInvite -> setState { copy(invite = null) }

        is GroupDetailIntent.AskGroupAction -> setState { copy(confirmGroupAction = intent.action) }

        GroupDetailIntent.ConfirmGroupAction -> runGroupAction()

        is GroupDetailIntent.RestoreExpense -> restoreExpense(intent.expense)

        GroupDetailIntent.ExportPdf -> exportPdf()

        is GroupDetailIntent.SearchChanged -> setState { copy(filters = filters.copy(query = intent.query)) }

        is GroupDetailIntent.CategoryFilterToggled -> setState {
            val chosen = filters.categories
            val next = if (intent.category in chosen) chosen - intent.category else chosen + intent.category
            copy(filters = filters.copy(categories = next))
        }

        is GroupDetailIntent.MemberFilterChanged -> setState {
            copy(filters = filters.copy(memberId = intent.memberId))
        }

        is GroupDetailIntent.DateFilterChanged -> setState { copy(filters = filters.copy(dateRange = intent.range)) }

        GroupDetailIntent.ClearFilters -> setState { copy(filters = ExpenseFilters()) }

        is GroupDetailIntent.FilterSheetShown -> setState { copy(showFilters = intent.shown) }

        is GroupDetailIntent.AskDeleteSettlement -> setState { copy(confirmDeleteSettlement = intent.settlement) }

        GroupDetailIntent.DismissDeleteSettlement -> setState { copy(confirmDeleteSettlement = null) }

        GroupDetailIntent.ConfirmDeleteSettlement -> deleteSettlement()

        GroupDetailIntent.DismissGroupAction ->
            setState { if (groupActionInProgress) this else copy(confirmGroupAction = null) }
    }

    private fun exportPdf() {
        val group = currentState.group ?: return
        viewModelScope.launch {
            when (val result = groups.summaryPdf(group.id)) {
                is AppResult.Success -> {
                    val name = GroupCsv.fileName(group).removeSuffix("-expenses.csv") + "-summary.pdf"
                    sendEffect(GroupDetailEffect.ExportFile(name, "application/pdf", result.value))
                }

                is AppResult.Failure -> sendEffect(GroupDetailEffect.ShowMessage(result.error.message))
            }
        }
    }

    private fun deleteSettlement() {
        val settlement = currentState.confirmDeleteSettlement ?: return
        setState { copy(confirmDeleteSettlement = null) }
        viewModelScope.launch {
            val message = when (val result = settlements.delete(settlement)) {
                is AppResult.Success -> "Payment deleted"
                is AppResult.Failure -> result.error.message
            }
            sendEffect(GroupDetailEffect.ShowMessage(message))
        }
    }

    private fun restoreExpense(expense: Expense) {
        viewModelScope.launch {
            val result = expenses.restore(expense)
            if (result is AppResult.Failure) sendEffect(GroupDetailEffect.ShowMessage(result.error.message))
        }
    }

    private fun runGroupAction() {
        val action = currentState.confirmGroupAction ?: return
        if (currentState.groupActionInProgress) return
        setState { copy(groupActionInProgress = true) }
        viewModelScope.launch {
            val result = when (action) {
                GroupAction.Leave -> groups.leave(currentState.groupId)
                GroupAction.Delete -> groups.delete(currentState.groupId)
            }
            setState { copy(groupActionInProgress = false, confirmGroupAction = null) }
            when (result) {
                is AppResult.Success -> sendEffect(GroupDetailEffect.Closed)
                is AppResult.Failure -> sendEffect(GroupDetailEffect.ShowMessage(result.error.message))
            }
        }
    }

    private fun openInvite() {
        setState { copy(invite = InviteDialog()) }
        viewModelScope.launch {
            val result = groups.createInvite(currentState.groupId)
            setState {
                if (invite == null) {
                    this // dismissed while loading
                } else {
                    copy(
                        invite = when (result) {
                            is AppResult.Success -> InviteDialog(invite = result.value)
                            is AppResult.Failure -> InviteDialog(error = result.error.message)
                        },
                    )
                }
            }
        }
    }

    private fun removeMember() {
        val member = currentState.confirmRemove ?: return
        if (currentState.removing) return
        setState { copy(removing = true) }
        viewModelScope.launch {
            val result = groups.removeMember(currentState.groupId, member.id)
            setState { copy(removing = false, confirmRemove = null) }
            sendEffect(
                GroupDetailEffect.ShowMessage(
                    when (result) {
                        is AppResult.Success -> "${member.name} was removed"
                        is AppResult.Failure -> result.error.message
                    },
                ),
            )
        }
    }

    private fun refresh(userInitiated: Boolean) {
        if (currentState.refreshing) return
        setState { copy(refreshing = true, loadError = null) }
        viewModelScope.launch {
            val error = (groups.refreshGroup(currentState.groupId) as? AppResult.Failure)?.error
            // Expenses are refreshed after the group so a removed member's cache is already gone.
            if (error == null) {
                expenses.refresh(currentState.groupId)
                settlements.refresh(currentState.groupId)
            }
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
