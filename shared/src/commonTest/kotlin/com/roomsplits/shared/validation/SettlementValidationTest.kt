package com.roomsplits.shared.validation

import com.roomsplits.shared.api.SettlementRequest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SettlementValidationTest {
    private val members = setOf("a", "b")
    private fun request(from: String = "b", to: String = "a", amount: Long = 500, currency: String = "INR") =
        SettlementRequest("id", from, to, amount, currency, LocalDate(2026, 12, 5))

    @Test
    fun aNormalPaymentIsValid() = assertTrue(SettlementValidation.errors(request(), members).isEmpty())

    @Test
    fun explainsWhatIsWrong() {
        assertEquals(mapOf("from" to "Choose who paid."), SettlementValidation.errors(request(from = "x"), members))
        assertEquals(
            mapOf("to" to "Someone can't pay themselves."),
            SettlementValidation.errors(request(to = "b"), members),
        )
        assertEquals(
            "Enter an amount greater than zero.",
            SettlementValidation.errors(request(amount = 0), members)["amount"],
        )
        assertEquals(setOf("currency"), SettlementValidation.errors(request(currency = "XYZ"), members).keys)
        val longNote = request().copy(note = "n".repeat(201), method = "m".repeat(31))
        assertEquals(setOf("note", "method"), SettlementValidation.errors(longNote, members).keys)
    }
}
