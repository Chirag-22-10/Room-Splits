package com.roomsplits.shared.balance

import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.Settlement

/** [from] should pay [to] this much. Amounts are minor units and always positive. */
data class Debt(val from: String, val to: String, val amount: Long, val currency: String)

/**
 * Where a group stands. [nets] is per currency, per member: positive means they get money back,
 * negative means they owe. [debts] say who pays whom to settle everything.
 */
data class GroupBalances(val nets: Map<String, Map<String, Long>>, val debts: List<Debt>) {
    val isSettled: Boolean get() = debts.isEmpty()

    fun netFor(memberId: String, currency: String): Long = nets[currency]?.get(memberId) ?: 0

    /** The member's balance in every currency they have one in. */
    fun netsFor(memberId: String): Map<String, Long> = nets.mapNotNull { (currency, members) ->
        members[memberId]?.takeIf { it != 0L }?.let { currency to it }
    }.toMap()

    fun debtsInvolving(memberId: String): List<Debt> = debts.filter { it.from == memberId || it.to == memberId }

    companion object {
        val Empty = GroupBalances(emptyMap(), emptyList())
    }
}

/**
 * Pure balance math, shared by the apps and the server.
 * Invariants: in every currency, nets sum to zero, and each member's debts add up to their net.
 */
object BalanceCalculator {
    /** Net per currency per member. Positive = gets back. */
    fun nets(expenses: List<Expense>, settlements: List<Settlement>): Map<String, Map<String, Long>> {
        val result = mutableMapOf<String, MutableMap<String, Long>>()
        fun add(currency: String, member: String, delta: Long) {
            val members = result.getOrPut(currency) { linkedMapOf() }
            members[member] = (members[member] ?: 0) + delta
        }
        for (expense in expenses) {
            expense.payers.forEach { add(expense.currency, it.memberId, it.amount) }
            expense.splits.forEach { add(expense.currency, it.memberId, -it.amount) }
        }
        for (settlement in settlements) {
            // Paying someone moves you towards zero: the payer gets "credit", the receiver is paid back.
            add(settlement.currency, settlement.fromMemberId, settlement.amount)
            add(settlement.currency, settlement.toMemberId, -settlement.amount)
        }
        return result
    }

    /**
     * Who owes whom without simplification: each expense is settled between its own debtors and payers,
     * then everything between the same two people is netted into one amount.
     */
    fun pairwiseDebts(expenses: List<Expense>, settlements: List<Settlement>): List<Debt> {
        // owed[currency][from to to] = how much from owes to, before netting the pair.
        val owed = mutableMapOf<String, MutableMap<Pair<String, String>, Long>>()
        fun owe(currency: String, from: String, to: String, amount: Long) {
            if (amount == 0L || from == to) return
            val pairs = owed.getOrPut(currency) { linkedMapOf() }
            pairs[from to to] = (pairs[from to to] ?: 0) + amount
        }
        for (expense in expenses) {
            val members = (expense.payers.map { it.memberId } + expense.splits.map { it.memberId }).distinct()
            val nets = members.associateWith { -expense.netFor(it) } // positive = gets back
            matchGreedily(nets).forEach { (from, to, amount) -> owe(expense.currency, from, to, amount) }
        }
        for (settlement in settlements) {
            owe(settlement.currency, settlement.toMemberId, settlement.fromMemberId, settlement.amount)
        }
        return owed.flatMap { (currency, pairs) ->
            val done = mutableSetOf<Pair<String, String>>()
            pairs.keys.mapNotNull { (a, b) ->
                if (!done.add(a to b) || !done.add(b to a)) return@mapNotNull null
                val net = (pairs[a to b] ?: 0) - (pairs[b to a] ?: 0)
                when {
                    net > 0 -> Debt(a, b, net, currency)
                    net < 0 -> Debt(b, a, -net, currency)
                    else -> null
                }
            }
        }
    }

    /** Balances for one group; [simplify] lets #38's simplification replace the pairwise debts. */
    fun forGroup(
        expenses: List<Expense>,
        settlements: List<Settlement>,
        simplify: ((Map<String, Map<String, Long>>) -> List<Debt>)? = null,
    ): GroupBalances {
        val nets = nets(expenses, settlements).mapValues { (_, members) -> members.filterValues { it != 0L } }
            .filterValues { it.isNotEmpty() }
        val debts = simplify?.invoke(nets) ?: pairwiseDebts(expenses, settlements)
        return GroupBalances(nets, debts)
    }

    /**
     * Pairs members who get money back with members who owe, in order, until everyone is at zero.
     * [nets] must sum to zero; positive = gets back.
     */
    internal fun matchGreedily(nets: Map<String, Long>): List<Triple<String, String, Long>> {
        val creditors = nets.filterValues { it > 0 }.map { it.key to it.value }.toMutableList()
        val debtors = nets.filterValues { it < 0 }.map { it.key to -it.value }.toMutableList()
        val result = mutableListOf<Triple<String, String, Long>>()
        var c = 0
        var d = 0
        while (c < creditors.size && d < debtors.size) {
            val amount = minOf(creditors[c].second, debtors[d].second)
            result += Triple(debtors[d].first, creditors[c].first, amount)
            creditors[c] = creditors[c].first to creditors[c].second - amount
            debtors[d] = debtors[d].first to debtors[d].second - amount
            if (creditors[c].second == 0L) c++
            if (debtors[d].second == 0L) d++
        }
        return result
    }
}

/** Everything needed to work out one group's balances. */
data class GroupLedger(val group: Group, val expenses: List<Expense>, val settlements: List<Settlement>)

/**
 * The signed-in user's balance with one person, across every group they share.
 * [amounts] per currency: positive means they owe you, negative means you owe them.
 */
data class FriendBalance(
    /** The person's user id, or "member:<id>" for someone added by name without an account. */
    val key: String,
    val name: String,
    val amounts: Map<String, Long>,
    /** The same, broken down per group id. */
    val byGroup: Map<String, Map<String, Long>>,
)

object OverallBalances {
    /**
     * Balances with every person [userId] has a debt with, from each group's debts (simplified or not,
     * whatever each group shows). People with accounts are matched across groups by user id.
     */
    fun forUser(
        userId: String,
        ledgers: List<GroupLedger>,
        balancesFor: (GroupLedger) -> GroupBalances = { BalanceCalculator.forGroup(it.expenses, it.settlements) },
    ): List<FriendBalance> {
        data class Entry(val name: String, val byGroup: MutableMap<String, MutableMap<String, Long>>)
        val friends = linkedMapOf<String, Entry>()
        for (ledger in ledgers) {
            val me = ledger.group.memberFor(userId) ?: continue
            for (debt in balancesFor(ledger).debtsInvolving(me.id)) {
                val otherId = if (debt.from == me.id) debt.to else debt.from
                val other = ledger.group.members.firstOrNull { it.id == otherId }
                val key = other?.userId ?: "member:$otherId"
                val signed = if (debt.to == me.id) debt.amount else -debt.amount
                val entry = friends.getOrPut(key) { Entry(other?.name ?: "Former member", linkedMapOf()) }
                val amounts = entry.byGroup.getOrPut(ledger.group.id) { linkedMapOf() }
                amounts[debt.currency] = (amounts[debt.currency] ?: 0) + signed
            }
        }
        return friends.map { (key, entry) ->
            val totals = linkedMapOf<String, Long>()
            entry.byGroup.values.forEach { perCurrency ->
                perCurrency.forEach { (currency, amount) -> totals[currency] = (totals[currency] ?: 0) + amount }
            }
            FriendBalance(key, entry.name, totals.filterValues { it != 0L }, entry.byGroup)
        }.filter { it.amounts.isNotEmpty() }
    }

    /** Totals per currency: what others owe you (positive) and what you owe (negative). */
    fun totals(friends: List<FriendBalance>): Pair<Map<String, Long>, Map<String, Long>> {
        val owedToYou = linkedMapOf<String, Long>()
        val youOwe = linkedMapOf<String, Long>()
        friends.forEach { friend ->
            friend.amounts.forEach { (currency, amount) ->
                val target = if (amount > 0) owedToYou else youOwe
                target[currency] = (target[currency] ?: 0) + amount
            }
        }
        return owedToYou to youOwe
    }
}
