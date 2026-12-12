package com.roomsplits.app.domain

import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.SettlementRepository
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Groups, then every group's expenses and payments in parallel: what the overall balances are built from. */
class RefreshEverything(
    private val groups: GroupRepository,
    private val expenses: ExpenseRepository,
    private val settlements: SettlementRepository,
) {
    suspend operator fun invoke(): AppResult<List<Group>> {
        val result = groups.refresh()
        if (result is AppResult.Success) {
            coroutineScope {
                result.value.flatMap { listOf(async { expenses.refresh(it.id) }, async { settlements.refresh(it.id) }) }
                    .awaitAll()
            }
        }
        return result
    }
}
