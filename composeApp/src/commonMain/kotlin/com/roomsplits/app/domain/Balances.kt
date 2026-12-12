package com.roomsplits.app.domain

import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.SettlementRepository
import com.roomsplits.shared.balance.FriendBalance
import com.roomsplits.shared.balance.GroupBalances
import com.roomsplits.shared.balance.GroupLedger
import com.roomsplits.shared.balance.OverallBalances
import com.roomsplits.shared.balance.balances
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn

/**
 * Live balances for one group, from the local cache: updates as soon as an expense or payment is
 * added, edited or deleted, online or not. Unsynced changes count too, so what you see matches the list.
 */
class GetGroupBalances(
    private val groups: GroupRepository,
    private val expenses: ExpenseRepository,
    private val settlements: SettlementRepository,
) {
    operator fun invoke(groupId: String): Flow<GroupBalances> = combine(
        groups.observeGroup(groupId),
        expenses.observeGroupExpenses(groupId),
        settlements.observeGroupSettlements(groupId),
    ) { group, localExpenses, payments ->
        if (group == null) {
            GroupBalances.Empty
        } else {
            GroupLedger(group, localExpenses.map { it.expense }, payments).balances()
        }
    }.flowOn(Dispatchers.Default)
}

/** Live balances with every person, across all groups, for the signed-in user. */
class GetOverallBalances(
    private val groups: GroupRepository,
    private val expenses: ExpenseRepository,
    private val settlements: SettlementRepository,
    private val auth: AuthRepository,
) {
    operator fun invoke(): Flow<List<FriendBalance>> = combine(
        groups.observeGroups(),
        expenses.observeAllExpenses(),
        settlements.observeAll(),
    ) { allGroups, allExpenses, allSettlements ->
        val userId = auth.currentUser?.id ?: return@combine emptyList()
        val expensesByGroup = allExpenses.map { it.expense }.groupBy { it.groupId }
        val settlementsByGroup = allSettlements.groupBy { it.groupId }
        val ledgers = allGroups.map { group ->
            GroupLedger(group, expensesByGroup[group.id].orEmpty(), settlementsByGroup[group.id].orEmpty())
        }
        OverallBalances.forUser(userId, ledgers)
    }.flowOn(Dispatchers.Default)
}
