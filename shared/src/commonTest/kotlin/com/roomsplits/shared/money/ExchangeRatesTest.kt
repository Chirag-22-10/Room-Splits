package com.roomsplits.shared.money

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class ExchangeRatesTest {
    // 1 INR buys 0.012 USD and 1.8 JPY.
    private val rates = ExchangeRates("INR", mapOf("USD" to 0.012, "JPY" to 1.8), Instant.fromEpochSeconds(0))

    @Test
    fun convertsBetweenAnyTwoKnownCurrencies() {
        assertEquals(1200L, rates.convert(1_000_00, "INR", "USD"), "₹1,000 ≈ $12.00")
        assertEquals(1_000_00L, rates.convert(1200, "USD", "INR"))
        assertEquals(1800L, rates.convert(1_000_00, "INR", "JPY"), "Yen has no decimals: ¥1,800")
        assertEquals(150L, rates.convert(100, "USD", "JPY"), "Between two non-base currencies: $1.00 ≈ ¥150")
        assertEquals(500L, rates.convert(500, "EUR", "EUR"), "Same currency is untouched")
        assertNull(rates.convert(500, "EUR", "INR"), "Unknown rate")
    }

    @Test
    fun totalsAcrossCurrencies() {
        assertEquals(2_000_00L, rates.total(mapOf("INR" to 1_000_00, "USD" to 1200), "INR"))
        assertEquals(-50_00L, rates.total(mapOf("INR" to 50_00, "USD" to -120), "INR"), "₹50 − $1.20 (₹100)")
        assertNull(rates.total(mapOf("INR" to 1, "GBP" to 1), "INR"))
    }
}
