package com.roomsplits.shared.export

import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.Settlement
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat

/**
 * A group's expenses and payments as CSV that spreadsheet apps open cleanly:
 * - one row per expense or payment, oldest first, then a total row per currency
 * - a column per member with what that row did to their balance (+ gets back, − owes), so columns sum to balances
 * - plain numbers ("1250.50", no symbols or grouping) so they can be added up
 * - RFC 4180 quoting, CRLF line ends, and a UTF-8 byte-order mark so Excel reads names like "Zoë" correctly
 * - cells starting with = + - @ are prefixed with ' so a description can never run as a formula
 */
object GroupCsv {
    fun build(group: Group, expenses: List<Expense>, settlements: List<Settlement>): String {
        val members = group.members
        val header =
            listOf("Date", "Type", "Description", "Category", "Amount", "Currency", "Paid by") + members.map { it.name }
        val rows = mutableListOf<List<String>>()
        val totals = linkedMapOf<String, LongArray>()

        data class Entry(val date: String, val cells: List<String>, val currency: String, val nets: LongArray)

        val entries = expenses.filter { it.deletedAt == null }.map { expense ->
            val nets = LongArray(members.size) { i -> -expense.netFor(members[i].id) }
            val paidBy = expense.payers.joinToString("; ") { payer -> nameOf(group, payer.memberId) }
            Entry(
                expense.date.toString(),
                listOf(
                    expense.date.toString(),
                    "Expense",
                    expense.description,
                    expense.category.label,
                    amount(expense.amount, expense.currency),
                    expense.currency,
                    paidBy,
                ),
                expense.currency,
                nets,
            )
        } + settlements.map { payment ->
            val nets = LongArray(members.size) { i ->
                when (members[i].id) {
                    payment.fromMemberId -> payment.amount
                    payment.toMemberId -> -payment.amount
                    else -> 0
                }
            }
            Entry(
                payment.date.toString(),
                listOf(
                    payment.date.toString(),
                    "Payment",
                    "${nameOf(group, payment.fromMemberId)} paid ${nameOf(group, payment.toMemberId)}" +
                        (payment.note?.let { " ($it)" } ?: ""),
                    "",
                    amount(payment.amount, payment.currency),
                    payment.currency,
                    nameOf(group, payment.fromMemberId),
                ),
                payment.currency,
                nets,
            )
        }

        for (entry in entries.sortedBy { it.date }) {
            rows += entry.cells + entry.nets.map { amount(it, entry.currency) }
            val sum = totals.getOrPut(entry.currency) { LongArray(members.size) }
            entry.nets.forEachIndexed { i, v -> sum[i] += v }
        }
        for ((currency, sums) in totals) {
            rows +=
                listOf("", "Balance", "Total balance in $currency", "", "", currency, "") +
                sums.map { amount(it, currency) }
        }

        return BOM + (listOf(header) + rows).joinToString(LINE_END, postfix = LINE_END) { row ->
            row.joinToString(",") { escape(it) }
        }
    }

    /** A safe file name: "flat-4b-expenses.csv". */
    fun fileName(group: Group): String {
        val slug = group.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "group" }
        return "$slug-expenses.csv"
    }

    private fun nameOf(group: Group, memberId: String) =
        group.members.firstOrNull { it.id == memberId }?.name ?: "Former member"

    private fun amount(minor: Long, currency: String) = MoneyFormat.plain(minor, Money.decimalsOf(currency))

    internal fun escape(raw: String): String {
        // Spreadsheet formula injection: a leading = + - @ (or tab/CR) would be evaluated. Numbers are exempt.
        val isNumber = raw.matches(Regex("-?\\d+(\\.\\d+)?"))
        val value = if (!isNumber && raw.isNotEmpty() && raw[0] in "=+-@\t\r") "'$raw" else raw
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' } || value != value.trim()
        return if (needsQuotes) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }

    const val MIME_TYPE = "text/csv"
    private const val BOM = "\uFEFF"
    private const val LINE_END = "\r\n"
}
