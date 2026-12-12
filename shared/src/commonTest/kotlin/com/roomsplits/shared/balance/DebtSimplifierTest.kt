package com.roomsplits.shared.balance

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DebtSimplifierTest {
    private fun simplify(vararg nets: Pair<String, Long>) = DebtSimplifier.simplify(mapOf("INR" to nets.toMap()))

    @Test
    fun aChainCollapsesToOnePayment() {
        // A owes B 100 and B owes C 100: A can pay C directly.
        assertEquals(listOf(Debt("A", "C", 100, "INR")), simplify("A" to -100L, "B" to 0L, "C" to 100L))
    }

    @Test
    fun biggestDebtorPaysBiggestCreditorFirst() {
        val debts = simplify("A" to 17250L, "B" to -5750L, "C" to -9250L, "D" to -2250L)
        assertEquals(
            listOf(Debt("C", "A", 9250, "INR"), Debt("B", "A", 5750, "INR"), Debt("D", "A", 2250, "INR")),
            debts,
        )
    }

    @Test
    fun usesFewerPaymentsThanPairwiseWhenItCan() {
        // Triangle: A→B 10, B→C 10, C→A 10 cancels out completely.
        assertTrue(simplify("A" to 0L, "B" to 0L, "C" to 0L).isEmpty())
        // Two creditors, two debtors, each pair exact: two payments.
        assertEquals(2, simplify("A" to 50L, "B" to 30L, "C" to -50L, "D" to -30L).size)
    }

    @Test
    fun tiesAreBrokenTheSameWayEveryTime() {
        val first = simplify("B" to 100L, "A" to 100L, "D" to -100L, "C" to -100L)
        repeat(5) { assertEquals(first, simplify("A" to 100L, "C" to -100L, "B" to 100L, "D" to -100L)) }
        assertEquals(listOf(Debt("C", "A", 100, "INR"), Debt("D", "B", 100, "INR")), first)
    }

    @Test
    fun balancesThatDoNotAddUpAreABug() {
        assertFailsWith<IllegalArgumentException> { simplify("A" to 10L, "B" to -5L) }
    }

    /** Property test over many random groups (seeded): simplifying never changes anyone's balance. */
    @Test
    fun simplifiedDebtsNetOutToTheSameBalances() {
        val random = Random(2026)
        repeat(2_000) {
            val people = List(random.nextInt(2, 12)) { "p$it" }
            val raw = people.dropLast(1).associateWith { random.nextLong(-1_000_000, 1_000_000) }
            val nets = raw + (people.last() to -raw.values.sum())

            val debts = DebtSimplifier.simplify(mapOf("INR" to nets))

            people.forEach { person ->
                val settled = debts.sumOf {
                    if (it.to ==
                        person
                    ) {
                        it.amount
                    } else if (it.from == person) {
                        -it.amount
                    } else {
                        0
                    }
                }
                assertEquals(nets.getValue(person), settled, "$person's balance is preserved: $nets -> $debts")
            }
            val nonZero = nets.values.count { it != 0L }
            assertTrue(debts.size <= maxOf(nonZero - 1, 0), "At most n - 1 payments: $nets -> $debts")
            assertTrue(debts.all { it.amount > 0 && it.from != it.to })
            // Nobody both pays and receives: simplification never routes money through someone.
            val payers = debts.map { it.from }.toSet()
            assertTrue(debts.none { it.to in payers })
        }
    }

    @Test
    fun simplifyingNeverNeedsMorePaymentsThanPairwise() {
        val random = Random(11)
        val people = listOf("A", "B", "C", "D", "E", "F")
        repeat(300) {
            val expenses = List(random.nextInt(1, 10)) { i ->
                val among = people.shuffled(random).take(random.nextInt(2, people.size + 1))
                val amount = random.nextLong(100, 100_000)
                val each = amount / among.size
                val splits = among.mapIndexed { index, m ->
                    com.roomsplits.shared.model.ExpenseSplit(
                        m,
                        0,
                        each + if (index == 0) amount - each * among.size else 0,
                    )
                }
                com.roomsplits.shared.model.Expense(
                    "e$i", "g", "x", amount, "INR", kotlinx.datetime.LocalDate(2026, 1, 1),
                    com.roomsplits.shared.split.SplitMode.EQUAL,
                    listOf(com.roomsplits.shared.model.Payment(people.random(random), amount)), splits,
                    createdBy = "u", createdAt = kotlin.time.Instant.fromEpochSeconds(0),
                    updatedAt = kotlin.time.Instant.fromEpochSeconds(0),
                )
            }
            val pairwise = BalanceCalculator.forGroup(expenses, emptyList())
            val simplified = BalanceCalculator.forGroup(expenses, emptyList(), DebtSimplifier::simplify)
            assertEquals(pairwise.nets, simplified.nets)
            assertTrue(simplified.debts.size <= pairwise.debts.size, "${simplified.debts} vs ${pairwise.debts}")
        }
    }
}
