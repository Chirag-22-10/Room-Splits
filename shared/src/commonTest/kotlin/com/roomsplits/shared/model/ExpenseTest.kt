package com.roomsplits.shared.model

import com.roomsplits.shared.split.SplitMode
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class ExpenseTest {
    private fun expense(payers: List<Payment>, splits: List<ExpenseSplit>) = Expense(
        id = "e1",
        groupId = "g1",
        description = "Dinner",
        amount = payers.sumOf { it.amount },
        currency = "INR",
        date = LocalDate(2026, 12, 5),
        splitMode = SplitMode.EQUAL,
        payers = payers,
        splits = splits,
        createdBy = "u1",
        createdAt = Instant.fromEpochSeconds(0),
        updatedAt = Instant.fromEpochSeconds(0),
    )

    @Test
    fun multiplePayersNetOutCorrectly() {
        // ₹900 dinner: Asha paid ₹600, Rahul ₹300, shared equally by Asha, Rahul and Meera.
        val dinner = expense(
            payers = listOf(Payment("asha", 60000), Payment("rahul", 30000)),
            splits = listOf(
                ExpenseSplit("asha", 0, 30000),
                ExpenseSplit("rahul", 0, 30000),
                ExpenseSplit("meera", 0, 30000),
            ),
        )
        assertEquals(-30000L, dinner.netFor("asha"), "Asha is owed ₹300")
        assertEquals(0L, dinner.netFor("rahul"), "Rahul paid exactly his share")
        assertEquals(30000L, dinner.netFor("meera"), "Meera owes ₹300")
        assertEquals(0L, listOf("asha", "rahul", "meera").sumOf { dinner.netFor(it) }, "Nets always cancel out")
    }

    @Test
    fun payingWithoutSharingStillCounts() {
        // Rahul paid for everyone but had none of it.
        val gift = expense(
            payers = listOf(Payment("rahul", 1000)),
            splits = listOf(ExpenseSplit("asha", 0, 500), ExpenseSplit("meera", 0, 500)),
        )
        assertEquals(-1000L, gift.netFor("rahul"))
        assertTrue(gift.involves("rahul"))
        assertFalse(gift.involves("vik"))
        assertEquals(0L, gift.netFor("vik"))
    }
}
