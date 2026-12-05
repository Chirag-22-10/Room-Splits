package com.roomsplits.app.ui.format

import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import kotlin.math.abs

/** "₹1,200.00" or "₹1,200.00 + $20.00" for amounts in several currencies; signs are dropped. */
fun formatAmounts(amounts: Map<String, Long>): String =
    amounts.entries.filter { it.value != 0L }.joinToString(" + ") { (currency, minor) ->
        MoneyFormat.display(Money(abs(minor), currency))
    }

/** Where someone stands, from their own point of view. Positive amounts are owed to them. */
enum class Standing { Owed, Owes, Settled }

fun standingOf(amounts: Map<String, Long>): Standing {
    val owed = amounts.values.filter { it > 0 }.sum()
    val owes = amounts.values.filter { it < 0 }.sum()
    return when {
        owed == 0L && owes == 0L -> Standing.Settled

        // Mixed currencies can point both ways; the larger side leads (exact figures are shown anyway).
        owed >= -owes -> Standing.Owed

        else -> Standing.Owes
    }
}
