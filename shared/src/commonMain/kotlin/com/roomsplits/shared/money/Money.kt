package com.roomsplits.shared.money

import com.roomsplits.shared.model.Currencies
import kotlinx.serialization.Serializable

/**
 * An amount of money in a currency's minor units (paise, cents...). Never a floating point number,
 * so sums and splits are exact.
 */
@Serializable
data class Money(val minor: Long, val currency: String) : Comparable<Money> {
    val decimals: Int get() = decimalsOf(currency)

    val isZero: Boolean get() = minor == 0L

    operator fun plus(other: Money): Money = Money(minor + sameCurrency(other).minor, currency)

    operator fun minus(other: Money): Money = Money(minor - sameCurrency(other).minor, currency)

    operator fun unaryMinus(): Money = Money(-minor, currency)

    override fun compareTo(other: Money): Int = minor.compareTo(sameCurrency(other).minor)

    /** "1234.50" style, without a symbol; see [MoneyFormat] for display. */
    fun toPlainString(): String = MoneyFormat.plain(minor, decimals)

    override fun toString(): String = "${toPlainString()} $currency"

    private fun sameCurrency(other: Money): Money {
        require(other.currency == currency) { "Currency mismatch: $currency vs ${other.currency}" }
        return other
    }

    companion object {
        /**
         * Upper bound for any single amount (10 billion rupees/dollars with 2 decimals). Small enough
         * that amount * weight in the split engine can never overflow a Long.
         */
        const val MAX_MINOR: Long = 1_000_000_000_000L

        fun zero(currency: String) = Money(0, currency)

        fun decimalsOf(currency: String): Int = Currencies.find(currency)?.decimals ?: 2
    }
}
