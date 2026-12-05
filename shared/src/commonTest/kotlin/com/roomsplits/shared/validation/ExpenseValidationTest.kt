package com.roomsplits.shared.validation

import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.split.SplitInput
import com.roomsplits.shared.split.SplitMode
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ExpenseValidationTest {
    private val members = setOf("a", "b", "c")

    private fun request(
        amount: Long = 900,
        payers: List<Payment> = listOf(Payment("a", amount)),
        mode: SplitMode = SplitMode.EQUAL,
        splits: List<SplitInput> = members.map { SplitInput(it) },
    ) = ExpenseRequest("id", "Dinner", amount, "INR", LocalDate(2026, 12, 5), mode, payers, splits)

    private fun fields(request: ExpenseRequest) =
        assertIs<ExpenseCheck.Invalid>(ExpenseValidation.check(request, members)).fields

    @Test
    fun validExpenseCarriesComputedShares() {
        val check = assertIs<ExpenseCheck.Valid>(ExpenseValidation.check(request(), members))
        assertEquals(
            listOf(ExpenseSplit("a", 0, 300), ExpenseSplit("b", 0, 300), ExpenseSplit("c", 0, 300)),
            check.splits,
        )
    }

    @Test
    fun payersMustCoverTheTotalExactly() {
        assertEquals("Choose who paid.", fields(request(payers = emptyList()))["payers"])
        assertEquals(
            "₹1.00 of the total still needs a payer.",
            fields(request(payers = listOf(Payment("a", 800))))["payers"],
        )
        assertEquals(
            "Payments are ₹1.00 more than the total.",
            fields(request(payers = listOf(Payment("a", 500), Payment("b", 500))))["payers"],
        )
        assertEquals(
            "Someone who paid isn't in this group.",
            fields(request(payers = listOf(Payment("z", 900))))["payers"],
        )
        assertEquals(
            "Someone is listed twice.",
            fields(request(payers = listOf(Payment("a", 400), Payment("a", 500))))["payers"],
        )
    }

    @Test
    fun splitErrorsUseTheEngineMessages() {
        val exact = request(mode = SplitMode.EXACT, splits = listOf(SplitInput("a", 500), SplitInput("b", 300)))
        assertEquals("₹1.00 left to assign.", fields(exact)["splits"])
        assertEquals(
            "Someone in the split isn't in this group.",
            fields(request(splits = listOf(SplitInput("x"))))["splits"],
        )
    }

    @Test
    fun basicFields() {
        assertEquals("Add a description.", ExpenseValidation.descriptionError("   "))
        assertEquals("Keep it under 100 characters.", ExpenseValidation.descriptionError("x".repeat(101)))
        assertEquals("Lunch at Café", ExpenseValidation.normalizeDescription("  Lunch   at\nCafé "))
        assertEquals("Enter an amount greater than zero.", ExpenseValidation.amountError(0))
        val tooLong = request().copy(notes = "n".repeat(501))
        assertEquals("Keep notes under 500 characters.", fields(tooLong)["notes"])
    }

    @Test
    fun badAmountSkipsDependentChecks() {
        // With no valid total, "payers don't add up" would just be noise.
        assertEquals(setOf("amount"), fields(request(amount = -5)).keys)
    }
}
