package com.roomsplits.shared.export

import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseCategory
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.model.Settlement
import com.roomsplits.shared.split.SplitMode
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class GroupCsvTest {
    private val t = Instant.fromEpochSeconds(0)
    private val group = Group(
        "g1", "Flat 4B", GroupType.HOME, "INR", true, "u1", t, t,
        listOf(Member("a", "u1", "Asha", joinedAt = t), Member("b", "u2", "Zoë \"Z\" Fernandes", joinedAt = t)),
    )
    private val dinner = Expense(
        "e1", "g1", "Dinner, drinks", 1_000_00, "INR", LocalDate(2026, 12, 2), SplitMode.EQUAL,
        listOf(Payment("a", 1_000_00)), listOf(ExpenseSplit("a", 0, 500_00), ExpenseSplit("b", 0, 500_00)),
        category = ExpenseCategory.DINING, createdBy = "u1", createdAt = t, updatedAt = t,
    )
    private val sneaky = dinner.copy(
        id = "e2",
        description = "=HYPERLINK(\"http://evil\")",
        amount = 200_00,
        date = LocalDate(2026, 12, 1),
        payers = listOf(Payment("b", 200_00)),
        splits = listOf(ExpenseSplit("a", 0, 100_00), ExpenseSplit("b", 0, 100_00)),
    )
    private val paid = Settlement(
        "s1", "g1", "b", "a", 300_00, "INR", LocalDate(2026, 12, 3),
        note = "UPI", createdBy = "u2", createdAt = t, updatedAt = t,
    )

    /** A minimal RFC 4180 reader, to prove the output round-trips. */
    private fun parse(csv: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        val text = csv.removePrefix("\uFEFF")
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> {
                    cell.append('"')
                    i++
                }

                c == '"' -> quoted = !quoted

                !quoted && c == ',' -> {
                    row += cell.toString()
                    cell.clear()
                }

                !quoted && c == '\r' && text.getOrNull(i + 1) == '\n' -> {
                    row += cell.toString()
                    cell.clear()
                    rows += row
                    row = mutableListOf()
                    i++
                }

                else -> cell.append(c)
            }
            i++
        }
        return rows
    }

    @Test
    fun spreadsheetsReadItBack() {
        val csv = GroupCsv.build(group, listOf(dinner, sneaky), listOf(paid))
        assertTrue(csv.startsWith("\uFEFF"), "UTF-8 byte-order mark for Excel")
        assertTrue(csv.endsWith("\r\n"))
        val rows = parse(csv)
        val zoe = "Zoë \"Z\" Fernandes"
        val columns = listOf("Date", "Type", "Description", "Category", "Amount", "Currency", "Paid by")
        assertEquals(columns + listOf("Asha", zoe), rows[0])
        // Oldest first.
        assertEquals("2026-12-01", rows[1][0])
        assertEquals("'=HYPERLINK(\"http://evil\")", rows[1][2], "Formulas are neutralised")
        assertEquals(
            listOf("2026-12-02", "Expense", "Dinner, drinks", "Food & drink", "1000.00", "INR", "Asha") +
                listOf("500.00", "-500.00"),
            rows[2],
        )
        assertEquals(
            listOf("2026-12-03", "Payment", "$zoe paid Asha (UPI)", "", "300.00", "INR", zoe, "-300.00", "300.00"),
            rows[3],
        )
        // Columns add up to the balances: Asha +500 −100 −300 = +100.
        assertEquals(listOf("", "Balance", "Total balance in INR", "", "", "INR", "", "100.00", "-100.00"), rows[4])
        assertEquals(5, rows.size)
    }

    @Test
    fun escapingFollowsTheRules() {
        assertEquals("plain", GroupCsv.escape("plain"))
        assertEquals("\"a,b\"", GroupCsv.escape("a,b"))
        assertEquals("\"say \"\"hi\"\"\"", GroupCsv.escape("say \"hi\""))
        assertEquals("\"two\nlines\"", GroupCsv.escape("two\nlines"))
        assertEquals("-500.00", GroupCsv.escape("-500.00"), "Negative numbers stay numbers")
        assertEquals("'-cmd", GroupCsv.escape("-cmd"))
        assertEquals("'@SUM(A1)", GroupCsv.escape("@SUM(A1)"))
    }

    @Test
    fun fileNamesAreSafe() {
        assertEquals("flat-4b-expenses.csv", GroupCsv.fileName(group))
        assertEquals("goa-trip-2026-expenses.csv", GroupCsv.fileName(group.copy(name = "Goa trip / 2026!")))
        assertEquals("group-expenses.csv", GroupCsv.fileName(group.copy(name = "🏠")))
    }
}
