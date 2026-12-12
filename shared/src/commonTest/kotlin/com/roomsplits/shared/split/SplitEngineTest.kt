package com.roomsplits.shared.split

import com.roomsplits.shared.money.Money
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

class SplitEngineTest {
    private fun ok(result: SplitResult): List<Long> =
        (result as? SplitResult.Ok)?.shares?.map { it.amount } ?: fail("Expected a split, got $result")

    private fun error(result: SplitResult): SplitError =
        (result as? SplitResult.Invalid)?.error ?: fail("Expected an error, got $result")

    private fun inputs(vararg values: Long) = values.mapIndexed { i, v -> SplitInput("m$i", v) }

    // Equal

    @Test
    fun equalSplitsEvenly() =
        assertEquals(listOf(2500L, 2500, 2500, 2500), ok(SplitEngine.split(10000, SplitMode.EQUAL, inputs(0, 0, 0, 0))))

    @Test
    fun equalGivesLeftoverPaiseToTheFirstPeople() {
        // ₹100.00 / 3 = 33.33 + 33.33 + 33.34: the extra paisa goes to the first person.
        assertEquals(listOf(3334L, 3333, 3333), ok(SplitEngine.equal(10000, listOf("a", "b", "c"))))
        // ₹0.05 / 3
        assertEquals(listOf(2L, 2, 1), ok(SplitEngine.equal(5, listOf("a", "b", "c"))))
    }

    @Test
    fun equalWithMorePeopleThanPaise() {
        assertEquals(listOf(1L, 1, 0, 0, 0), ok(SplitEngine.equal(2, listOf("a", "b", "c", "d", "e"))))
    }

    @Test
    fun singleParticipantPaysEverything() = assertEquals(listOf(999L), ok(SplitEngine.equal(999, listOf("a"))))

    @Test
    fun resultKeepsMemberOrder() {
        val shares = (SplitEngine.equal(100, listOf("z", "a", "m")) as SplitResult.Ok).shares
        assertEquals(listOf("z", "a", "m"), shares.map { it.memberId })
    }

    // Exact

    @Test
    fun exactAmountsMustAddUp() {
        assertEquals(listOf(700L, 300), ok(SplitEngine.split(1000, SplitMode.EXACT, inputs(700, 300))))
        assertEquals(
            SplitError.ExactMismatch(900, 100),
            error(SplitEngine.split(1000, SplitMode.EXACT, inputs(600, 300))),
        )
        assertEquals(
            SplitError.ExactMismatch(1100, -100),
            error(SplitEngine.split(1000, SplitMode.EXACT, inputs(800, 300))),
        )
    }

    @Test
    fun exactAllowsZeroForSomeone() =
        assertEquals(listOf(1000L, 0), ok(SplitEngine.split(1000, SplitMode.EXACT, inputs(1000, 0))))

    // Percent

    @Test
    fun percentSplit() {
        // 50% / 30% / 20% of ₹999.99: the two leftover paise go to the largest remainders.
        assertEquals(
            listOf(49999L, 30000, 20000),
            ok(SplitEngine.split(99999, SplitMode.PERCENT, inputs(5000, 3000, 2000))),
        )
    }

    @Test
    fun percentThirdsRoundToTheExactTotal() {
        val amounts = ok(SplitEngine.split(10000, SplitMode.PERCENT, inputs(3333, 3333, 3334)))
        assertEquals(listOf(3333L, 3333, 3334), amounts)
    }

    @Test
    fun percentMustTotal100() {
        assertEquals(
            SplitError.PercentMismatch(9000),
            error(SplitEngine.split(1000, SplitMode.PERCENT, inputs(5000, 4000))),
        )
        assertEquals(
            SplitError.PercentMismatch(11000),
            error(SplitEngine.split(1000, SplitMode.PERCENT, inputs(6000, 5000))),
        )
    }

    // Shares

    @Test
    fun sharesAreProportional() {
        // Two people in the big room (2 shares) and one in the small room (1 share) of ₹30,001.
        assertEquals(
            listOf(1200040L, 1200040, 600020),
            ok(SplitEngine.split(3000100, SplitMode.SHARES, inputs(2, 2, 1))),
        )
    }

    @Test
    fun zeroSharesMeansNothingOwed() {
        assertEquals(listOf(100L, 0, 0), ok(SplitEngine.split(100, SplitMode.SHARES, inputs(1, 0, 0))))
        assertEquals(listOf(0L, 51, 50), ok(SplitEngine.split(101, SplitMode.SHARES, inputs(0, 1, 1))))
    }

    @Test
    fun sharesNeedSomething() {
        assertEquals(SplitError.NoShares, error(SplitEngine.split(100, SplitMode.SHARES, inputs(0, 0))))
        assertEquals(
            SplitError.TooManyShares,
            error(SplitEngine.split(100, SplitMode.SHARES, inputs(SplitEngine.MAX_SHARES + 1))),
        )
    }

    // Common validation

    @Test
    fun commonValidation() {
        assertEquals(SplitError.NoParticipants, error(SplitEngine.split(100, SplitMode.EQUAL, emptyList())))
        assertEquals(SplitError.NonPositiveTotal, error(SplitEngine.equal(0, listOf("a"))))
        assertEquals(SplitError.NonPositiveTotal, error(SplitEngine.equal(-5, listOf("a"))))
        assertEquals(SplitError.TotalTooLarge, error(SplitEngine.equal(Money.MAX_MINOR + 1, listOf("a"))))
        assertEquals(SplitError.DuplicateMember("a"), error(SplitEngine.equal(100, listOf("a", "a"))))
        assertEquals(SplitError.NegativeValue("m1"), error(SplitEngine.split(100, SplitMode.EXACT, inputs(200, -100))))
    }

    @Test
    fun largestAmountsDoNotOverflow() {
        val amounts = ok(SplitEngine.split(Money.MAX_MINOR, SplitMode.SHARES, inputs(SplitEngine.MAX_SHARES, 1, 3)))
        assertEquals(Money.MAX_MINOR, amounts.sum())
    }

    @Test
    fun errorMessagesExplainWhatIsLeft() {
        assertEquals("₹1.00 left to assign.", SplitError.ExactMismatch(900, 100).message("INR"))
        assertEquals("$2.50 more than the total.", SplitError.ExactMismatch(1250, -250).message("USD"))
        assertEquals("10% left to assign.", SplitError.PercentMismatch(9000).message("INR"))
        assertEquals("0.5% over 100%.", SplitError.PercentMismatch(10050).message("INR"))
    }

    // Properties, checked over many random cases with a fixed seed.

    @Test
    fun everySplitSumsToTheTotalAndStaysFair() {
        val random = Random(42)
        repeat(2_000) {
            val total = random.nextLong(1, 10_000_000)
            val count = random.nextInt(1, 12)
            val mode = listOf(SplitMode.EQUAL, SplitMode.PERCENT, SplitMode.SHARES).random(random)
            val values = when (mode) {
                SplitMode.PERCENT -> randomPercents(count, random)

                SplitMode.SHARES -> List(count) { random.nextLong(0, 5) }.let {
                    if (it.sum() ==
                        0L
                    ) {
                        it.mapIndexed { i, v -> if (i == 0) 1 else v }
                    } else {
                        it
                    }
                }

                else -> List(count) { 0L }
            }
            val amounts = ok(SplitEngine.split(total, mode, inputs(*values.toLongArray())))
            assertEquals(total, amounts.sum(), "$mode $total $values")
            assertTrue(amounts.all { it >= 0 })
            // Nobody is more than one minor unit away from their exact proportional share.
            val weights = if (mode == SplitMode.EQUAL) List(count) { 1L } else values
            val weightSum = weights.sum().toDouble()
            amounts.zip(weights).forEach { (amount, weight) ->
                val exact = total * (weight / weightSum)
                assertTrue(kotlin.math.abs(amount - exact) < 1.0 + 1e-6, "$mode $total $values -> $amounts")
            }
        }
    }

    private fun randomPercents(count: Int, random: Random): List<Long> {
        val cuts = List(count - 1) { random.nextLong(0, SplitEngine.PERCENT_TOTAL + 1) }.sorted()
        return (listOf(0L) + cuts + SplitEngine.PERCENT_TOTAL).zipWithNext { a, b -> b - a }
    }
}
