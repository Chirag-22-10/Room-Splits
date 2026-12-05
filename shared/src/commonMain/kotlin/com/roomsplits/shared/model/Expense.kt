package com.roomsplits.shared.model

import com.roomsplits.shared.split.SplitMode
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** How much one member paid towards an expense, in minor units. */
@Serializable
data class Payment(val memberId: String, val amount: Long)

/**
 * One member's part of an expense. [value] is what was entered for the split mode (an exact amount,
 * basis points or shares); [amount] is what they owe, in minor units, computed by the split engine.
 */
@Serializable
data class ExpenseSplit(val memberId: String, val value: Long, val amount: Long)

/**
 * A shared cost. Payers paid [amount] in total; splits say how it's shared. Both always sum to [amount].
 * Members are referred to by member id, so placeholders take part like anyone else.
 */
@Serializable
data class Expense(
    val id: String,
    val groupId: String,
    val description: String,
    val amount: Long,
    val currency: String,
    val date: LocalDate,
    val splitMode: SplitMode,
    val payers: List<Payment>,
    val splits: List<ExpenseSplit>,
    val notes: String? = null,
    val category: ExpenseCategory = ExpenseCategory.GENERAL,
    val receipt: ReceiptInfo? = null,
    /** User id of whoever added it. */
    val createdBy: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    /** Server version: goes up by one with every change. */
    val version: Int = 1,
    /** Set on tombstones from delta sync (`updatedSince`): the expense was deleted at this time. */
    val deletedAt: Instant? = null,
) {
    /** What [memberId] owes for this expense minus what they paid: positive means they owe. */
    fun netFor(memberId: String): Long = splits.filter { it.memberId == memberId }.sumOf { it.amount } -
        payers.filter { it.memberId == memberId }.sumOf { it.amount }

    fun involves(memberId: String): Boolean =
        payers.any { it.memberId == memberId } || splits.any { it.memberId == memberId && it.amount > 0 }
}
