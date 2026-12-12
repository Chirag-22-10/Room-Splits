package com.roomsplits.app.ui.screens.expenses

import com.roomsplits.app.data.repository.LocalExpense
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseCategory
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.Settlement
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** Quick date ranges: picking dates on a phone is slow, and these cover nearly every search. */
enum class DateRange(val label: String) {
    ThisMonth("This month"),
    Last30Days("Last 30 days"),
    LastThreeMonths("Last 3 months"),
    ThisYear("This year"),
    ;

    fun contains(date: LocalDate, today: LocalDate): Boolean = when (this) {
        ThisMonth -> date.year == today.year && date.month == today.month
        Last30Days -> date >= today.minus(DatePeriod(days = 29)) && date <= today
        LastThreeMonths -> date >= today.minus(DatePeriod(months = 3)) && date <= today
        ThisYear -> date.year == today.year
    }
}

/** What the expense list is narrowed to. Empty means everything. */
data class ExpenseFilters(
    val query: String = "",
    val categories: Set<ExpenseCategory> = emptySet(),
    /** Only expenses and payments this member paid or shares in. */
    val memberId: String? = null,
    val dateRange: DateRange? = null,
) {
    /** Filters other than the search text, for the badge on the filter button. */
    val activeCount: Int get() = categories.size + listOfNotNull(memberId, dateRange).size

    val isActive: Boolean get() = query.isNotBlank() || activeCount > 0

    fun matches(expense: Expense, group: Group, today: LocalDate): Boolean {
        if (categories.isNotEmpty() && expense.category !in categories) return false
        if (memberId != null && !expense.involves(memberId)) return false
        if (dateRange != null && !dateRange.contains(expense.date, today)) return false
        val words = terms()
        if (words.isEmpty()) return true
        val payers = expense.payers.mapNotNull { payer -> group.members.firstOrNull { it.id == payer.memberId }?.name }
        val haystack = listOfNotNull(
            expense.description,
            expense.notes,
            expense.category.label,
            MoneyFormat.plain(expense.amount, Money.decimalsOf(expense.currency)),
            MoneyFormat.editable(expense.amount, Money.decimalsOf(expense.currency)),
        ) + payers
        // Every word must appear somewhere: "rent dec" finds "Rent — December".
        return words.all { word -> haystack.any { it.lowercase().contains(word) } }
    }

    /** Payments have no category, so a category filter hides them. */
    fun matches(payment: Settlement, group: Group, today: LocalDate): Boolean {
        if (categories.isNotEmpty()) return false
        if (memberId != null && memberId != payment.fromMemberId && memberId != payment.toMemberId) return false
        if (dateRange != null && !dateRange.contains(payment.date, today)) return false
        val words = terms()
        if (words.isEmpty()) return true
        val names = listOf(payment.fromMemberId, payment.toMemberId).mapNotNull { id ->
            group.members.firstOrNull {
                it.id ==
                    id
            }?.name
        }
        val haystack = listOfNotNull("payment", "paid", payment.note, payment.method) + names
        return words.all { word -> haystack.any { it.lowercase().contains(word) } }
    }

    private fun terms() = query.lowercase().split(' ', ',').map(String::trim).filter(String::isNotEmpty)
}

fun List<LocalExpense>.filtered(filters: ExpenseFilters, group: Group, today: LocalDate) =
    if (!filters.isActive) this else filter { filters.matches(it.expense, group, today) }

fun List<Settlement>.filteredPayments(filters: ExpenseFilters, group: Group, today: LocalDate) =
    if (!filters.isActive) this else filter { filters.matches(it, group, today) }
