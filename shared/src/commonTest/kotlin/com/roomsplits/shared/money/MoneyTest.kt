package com.roomsplits.shared.money

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class MoneyTest {
    @Test
    fun parsesWhatPeopleType() {
        assertEquals(123450L, MoneyFormat.parse("1,234.50", 2))
        assertEquals(1250L, MoneyFormat.parse("12.5", 2))
        assertEquals(1200L, MoneyFormat.parse(" 12 ", 2))
        assertEquals(75L, MoneyFormat.parse(".75", 2))
        assertEquals(1200L, MoneyFormat.parse("12.", 2))
        assertEquals(1500L, MoneyFormat.parse("1500", 0))
        assertEquals(0L, MoneyFormat.parse("0", 2))
    }

    @Test
    fun rejectsWhatIsNotAnAmount() {
        listOf("", ".", "abc", "12.345", "-5", "1.2.3", "1e5", "12,5.0.1").forEach {
            assertNull(MoneyFormat.parse(it, 2), it)
        }
        assertNull(MoneyFormat.parse("12.5", 0), "Yen has no decimals")
    }

    @Test
    fun plainAndEditableText() {
        assertEquals("1234.50", MoneyFormat.plain(123450, 2))
        assertEquals("0.05", MoneyFormat.plain(5, 2))
        assertEquals("-3.00", MoneyFormat.plain(-300, 2))
        assertEquals("1200", MoneyFormat.plain(1200, 0))
        assertEquals("12.5", MoneyFormat.editable(1250, 2))
        assertEquals("12", MoneyFormat.editable(1200, 2))
        assertEquals("33.33", MoneyFormat.editable(3333, 2))
    }

    @Test
    fun displayUsesSymbolsAndGrouping() {
        assertEquals("₹1,00,000.00", MoneyFormat.display(Money(10_000_000, "INR")))
        assertEquals("₹12,34,567.89", MoneyFormat.display(Money(123_456_789, "INR")))
        assertEquals("$1,234,567.89", MoneyFormat.display(Money(123_456_789, "USD")))
        assertEquals("-€3.05", MoneyFormat.display(Money(-305, "EUR")))
        assertEquals("¥1,200", MoneyFormat.display(Money(1200, "JPY")))
        assertEquals("AED 12.00", MoneyFormat.display(Money(1200, "AED")))
        assertEquals("999.00", MoneyFormat.display(Money(99900, "USD"), showSymbol = false))
    }

    @Test
    fun arithmeticRequiresTheSameCurrency() {
        assertEquals(Money(350, "INR"), Money(200, "INR") + Money(150, "INR"))
        assertEquals(Money(-50, "INR"), Money(100, "INR") - Money(150, "INR"))
        assertFailsWith<IllegalArgumentException> { Money(1, "INR") + Money(1, "USD") }
    }

    @Test
    fun parseThenPlainRoundTrips() {
        listOf("0.01", "10.00", "99999.99", "1.10").forEach {
            assertEquals(it, MoneyFormat.plain(MoneyFormat.parse(it, 2)!!, 2))
        }
    }
}
