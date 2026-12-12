package com.roomsplits.shared.balance

import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.model.Settlement
import com.roomsplits.shared.split.SplitEngine
import com.roomsplits.shared.split.SplitMode
import com.roomsplits.shared.split.SplitResult
import kotlinx.datetime.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class BalancesTest {
    private val t = Instant.fromEpochSeconds(0)
    private val day = LocalDate(2026, 12, 1)

    private fun expense(
        id: String,
        amount: Long,
        payers: Map<String, Long>,
        among: List<String>,
        currency: String = "INR",
    ): Expense {
        val shares = (SplitEngine.equal(amount, among) as SplitResult.Ok).shares
        return Expense(
            id, "g", id, amount, currency, day, SplitMode.EQUAL,
            payers.map { Payment(it.key, it.value) }, shares.map { ExpenseSplit(it.memberId, 0, it.amount) },
            createdBy = "u1", createdAt = t, updatedAt = t,
        )
    }

    private fun settlement(from: String, to: String, amount: Long, currency: String = "INR") =
        Settlement("s-$from-$to", "g", from, to, amount, currency, day, createdBy = "u1", createdAt = t, updatedAt = t)

    /**
     * The hand-calculated fixture (amounts in paise). A, B and C share a flat; D is a friend at dinner.
     *  - Rent ₹300 paid by A, split A/B/C: each owes ₹100.
     *  - Groceries ₹30 paid by B, split A/B: ₹15 each.
     *  - Dinner ₹90 paid by A (₹60) and C (₹30), split A/B/C/D: ₹22.50 each.
     *  - B pays A ₹50.
     * By hand: A +20000 -1500 +3750 -5000 = +17250; B -10000 +1500 -2250 +5000 = -5750;
     *          C -10000 +750 = -9250; D -2250. Sum 0.
     */
    private val flat = listOf(
        expense("rent", 30000, mapOf("A" to 30000), listOf("A", "B", "C")),
        expense("groceries", 3000, mapOf("B" to 3000), listOf("A", "B")),
        expense("dinner", 9000, mapOf("A" to 6000, "C" to 3000), listOf("A", "B", "C", "D")),
    )
    private val paidBack = listOf(settlement("B", "A", 5000))

    @Test
    fun netsMatchTheHandCalculation() {
        val nets = BalanceCalculator.nets(flat, paidBack).getValue("INR")
        assertEquals(mapOf("A" to 17250L, "B" to -5750L, "C" to -9250L, "D" to -2250L), nets)
    }

    @Test
    fun pairwiseDebtsMatchTheHandCalculation() {
        // Rent: B→A 100, C→A 100. Groceries: A→B 15. Dinner: B→A 22.50, D→A 15, D→C 7.50.
        // Settlement: B paid A 50. Netted: B→A (100 + 22.50) - (15 + 50) = 57.50.
        val debts = BalanceCalculator.pairwiseDebts(flat, paidBack).toSet()
        assertEquals(
            setOf(
                Debt("B", "A", 5750, "INR"),
                Debt("C", "A", 10000, "INR"),
                Debt("D", "A", 1500, "INR"),
                Debt("D", "C", 750, "INR"),
            ),
            debts,
        )
    }

    @Test
    fun groupBalancesHideZerosAndKnowWhenSettled() {
        val balances = BalanceCalculator.forGroup(flat, paidBack)
        assertEquals(17250L, balances.netFor("A", "INR"))
        assertEquals(0L, balances.netFor("Z", "INR"))
        assertEquals(listOf(Debt("B", "A", 5750, "INR")), balances.debtsInvolving("B"))

        val square = BalanceCalculator.forGroup(
            listOf(expense("lunch", 1000, mapOf("A" to 1000), listOf("A", "B"))),
            listOf(settlement("B", "A", 500)),
        )
        assertTrue(square.isSettled)
        assertTrue(square.nets.isEmpty())
        assertTrue(BalanceCalculator.forGroup(emptyList(), emptyList()).isSettled)
    }

    @Test
    fun currenciesAreKeptApart() {
        val trip = listOf(
            expense("hotel", 10000, mapOf("A" to 10000), listOf("A", "B"), currency = "THB"),
            expense("cab", 2000, mapOf("B" to 2000), listOf("A", "B"), currency = "INR"),
        )
        val balances = BalanceCalculator.forGroup(trip, emptyList())
        assertEquals(mapOf("THB" to 5000L, "INR" to -1000L), balances.netsFor("A"))
        assertEquals(setOf(Debt("B", "A", 5000, "THB"), Debt("A", "B", 1000, "INR")), balances.debts.toSet())
    }

    @Test
    fun overallBalancesAddUpAcrossGroups() {
        fun member(id: String, user: String?) = Member(id, user, id, joinedAt = t)
        val flatGroup = Group(
            "flat", "Flat", GroupType.HOME, "INR", true, "uA", t, t,
            listOf(member("A", "uA"), member("B", "uB"), member("C", "uC"), member("D", null)),
        )
        // A second group where member ids differ but B is the same person (user uB).
        val tripGroup =
            Group(
                "trip", "Goa", GroupType.TRIP, "INR", true, "uA", t, t,
                listOf(
                    member("a2", "uA"),
                    member("b2", "uB"),
                ),
            )
        val trip = listOf(expense("ferry", 4000, mapOf("b2" to 4000), listOf("a2", "b2")))

        val friends = OverallBalances.forUser(
            "uA",
            listOf(GroupLedger(flatGroup, flat, paidBack), GroupLedger(tripGroup, trip, emptyList())),
        ).associateBy { it.key }

        assertEquals(mapOf("INR" to 3750L), friends.getValue("uB").amounts, "B owes 57.50 here, A owes B 20 there")
        assertEquals(
            mapOf("flat" to mapOf("INR" to 5750L), "trip" to mapOf("INR" to -2000L)),
            friends.getValue("uB").byGroup,
        )
        // The flat simplifies debts, so C and D pay A directly (no D→C leg).
        assertEquals(mapOf("INR" to 9250L), friends.getValue("uC").amounts)
        assertEquals(mapOf("INR" to 2250L), friends.getValue("member:D").amounts)
        assertEquals("D", friends.getValue("member:D").name)

        val (owedToYou, youOwe) = OverallBalances.totals(friends.values.toList())
        assertEquals(mapOf("INR" to 15250L), owedToYou)
        assertTrue(youOwe.isEmpty())

        // With simplification off the flat shows pairwise debts; the total is the same either way.
        val pairwise = OverallBalances.forUser(
            "uA",
            listOf(GroupLedger(flatGroup.copy(simplifyDebts = false), flat, paidBack)),
        ).associateBy { it.key }
        assertEquals(mapOf("INR" to 10000L), pairwise.getValue("uC").amounts)
        assertEquals(mapOf("INR" to 1500L), pairwise.getValue("member:D").amounts)
        assertEquals(mapOf("INR" to 17250L), OverallBalances.totals(pairwise.values.toList()).first)
    }

    @Test
    fun balancesAlwaysAddUp() {
        val random = Random(7)
        val people = listOf("A", "B", "C", "D", "E")
        repeat(300) {
            val expenses = List(random.nextInt(1, 8)) { i ->
                val among = people.shuffled(random).take(random.nextInt(1, people.size + 1))
                val payer = people.random(random)
                expense("e$i", random.nextLong(1, 500_000), emptyMap(), among).let { e ->
                    e.copy(payers = listOf(Payment(payer, e.amount)))
                }
            }
            val settlements = List(random.nextInt(0, 3)) {
                val (from, to) = people.shuffled(random).take(2)
                settlement(from, to, random.nextLong(1, 100_000))
            }
            val balances = BalanceCalculator.forGroup(expenses, settlements)
            val nets = balances.nets["INR"].orEmpty()
            assertEquals(0L, nets.values.sum(), "Nets cancel out")
            people.forEach { person ->
                val fromDebts = balances.debts.sumOf {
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
                assertEquals(nets[person] ?: 0, fromDebts, "Debts explain $person's balance")
            }
            assertTrue(balances.debts.all { it.amount > 0 && it.from != it.to })
        }
    }
}
