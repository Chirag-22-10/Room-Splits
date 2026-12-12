package com.roomsplits.shared.money

import com.roomsplits.shared.model.Currencies

/** Text <-> minor units without floating point. Shared by amount fields, percentages and display. */
object MoneyFormat {
    /**
     * Parses what a person typed ("1,234.5", " 12 ", ".75") into minor units with [decimals] places.
     * Returns null for anything that isn't a plain non-negative number or has too many decimals.
     */
    fun parse(text: String, decimals: Int): Long? {
        val cleaned = text.trim().replace(",", "").replace(" ", "")
        if (cleaned.isEmpty() || cleaned == ".") return null
        val parts = cleaned.split('.')
        if (parts.size > 2) return null
        val whole = parts[0]
        val fraction = parts.getOrElse(1) { "" }
        if (!whole.all(Char::isDigit) || !fraction.all(Char::isDigit)) return null
        if (fraction.length > decimals) return null
        if (whole.length > 15) return null
        val wholeValue = if (whole.isEmpty()) 0L else whole.toLong()
        val fractionValue = if (decimals == 0) 0L else fraction.padEnd(decimals, '0').toLong()
        return wholeValue * pow10(decimals) + fractionValue
    }

    /** Minor units to "1234.50" (no grouping, no symbol). Handy for editable text fields. */
    fun plain(minor: Long, decimals: Int): String {
        if (decimals == 0) return minor.toString()
        val negative = minor < 0
        val abs = if (negative) -minor else minor
        val factor = pow10(decimals)
        val whole = abs / factor
        val fraction = (abs % factor).toString().padStart(decimals, '0')
        return (if (negative) "-" else "") + "$whole.$fraction"
    }

    /** Like [plain] but drops a zero fraction: 1250 -> "12.5", 1200 -> "12". For editing values. */
    fun editable(minor: Long, decimals: Int): String = plain(minor, decimals).let {
        if (decimals == 0) it else it.trimEnd('0').trimEnd('.')
    }

    /**
     * Display text with symbol and grouping: "₹1,234.50", "-$3.00", "¥1,200".
     * Indian rupee amounts use lakh grouping (₹1,00,000.00), everything else groups by thousands.
     */
    fun display(money: Money, showSymbol: Boolean = true): String {
        val decimals = money.decimals
        val negative = money.minor < 0
        val abs = if (negative) -money.minor else money.minor
        val factor = pow10(decimals)
        val whole = group((abs / factor).toString(), indian = money.currency == "INR")
        val fraction = if (decimals == 0) "" else "." + (abs % factor).toString().padStart(decimals, '0')
        val symbol = if (showSymbol) symbolOf(money.currency) else ""
        return (if (negative) "-" else "") + symbol + whole + fraction
    }

    fun symbolOf(currency: String): String {
        val symbol = Currencies.find(currency)?.symbol ?: return "$currency "
        // Letter-only symbols read better with a space: "AED 12.00", "CHF 5.00".
        return if (symbol.all(Char::isLetter)) "$symbol " else symbol
    }

    private fun group(digits: String, indian: Boolean): String {
        if (digits.length <= 3) return digits
        val head = digits.dropLast(3)
        val tail = digits.takeLast(3)
        val size = if (indian) 2 else 3
        return head.reversed().chunked(size).joinToString(",").reversed() + "," + tail
    }

    internal fun pow10(n: Int): Long {
        var r = 1L
        repeat(n) { r *= 10 }
        return r
    }
}
