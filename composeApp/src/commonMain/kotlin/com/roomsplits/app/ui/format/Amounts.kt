package com.roomsplits.app.ui.format

import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import kotlin.math.abs

/** "₹1,200.00" or "₹1,200.00 + $20.00" for amounts in several currencies; signs are dropped. */
fun formatAmounts(amounts: Map<String, Long>): String =
    amounts.entries.filter { it.value != 0L }.joinToString(" + ") { (currency, minor) ->
        MoneyFormat.display(Money(abs(minor), currency))
    }
