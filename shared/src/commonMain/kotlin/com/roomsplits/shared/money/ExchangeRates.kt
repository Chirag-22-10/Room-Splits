package com.roomsplits.shared.money

import kotlinx.serialization.Serializable
import kotlin.math.roundToLong
import kotlin.time.Instant

/**
 * How many units of each currency one unit of [base] buys, e.g. base INR: {"USD": 0.012, "EUR": 0.011}.
 * Only for "≈" totals: balances themselves are never converted, so nobody's debt changes with the market.
 */
@Serializable
data class ExchangeRates(val base: String, val rates: Map<String, Double>, val fetchedAt: Instant) {
    /** [minor] units of [from] in minor units of [to], or null if either rate is unknown. */
    fun convert(minor: Long, from: String, to: String): Long? {
        if (from == to) return minor
        val fromRate = rateOf(from) ?: return null
        val toRate = rateOf(to) ?: return null
        val major = minor / pow10(Money.decimalsOf(from))
        return (major / fromRate * toRate * pow10(Money.decimalsOf(to))).roundToLong()
    }

    /** Sum of [amounts] (per currency) in [target], or null if any currency can't be converted. */
    fun total(amounts: Map<String, Long>, target: String): Long? =
        amounts.entries.fold(0L as Long?) { sum, (currency, minor) ->
            sum?.let { s -> convert(minor, currency, target)?.let { s + it } }
        }

    private fun rateOf(currency: String): Double? = if (currency == base) 1.0 else rates[currency]?.takeIf { it > 0 }

    private fun pow10(n: Int): Double {
        var r = 1.0
        repeat(n) { r *= 10 }
        return r
    }
}
