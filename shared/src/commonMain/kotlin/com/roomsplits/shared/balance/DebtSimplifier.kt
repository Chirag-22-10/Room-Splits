package com.roomsplits.shared.balance

/**
 * Turns balances into as few payments as practical: repeatedly, whoever owes the most pays whoever
 * is owed the most, as much as one of them needs. Each step settles at least one person, so a group
 * of n people with balances needs at most n - 1 payments (and often fewer). Finding the true minimum
 * is NP-hard; this greedy rule is the standard, predictable approximation.
 *
 * Only balances are used, so everyone's net position is exactly what it was before simplifying.
 */
object DebtSimplifier {
    /** [nets] per currency per member, positive = gets back. Each currency is simplified on its own. */
    fun simplify(nets: Map<String, Map<String, Long>>): List<Debt> =
        nets.flatMap { (currency, members) -> simplifyCurrency(currency, members) }

    private fun simplifyCurrency(currency: String, nets: Map<String, Long>): List<Debt> {
        require(nets.values.sum() == 0L) { "Balances in $currency must sum to zero" }
        // Ties are broken by member id so the same balances always give the same payments.
        val creditors = nets.filterValues { it > 0 }.toMutableMap()
        val debtors = nets.filterValues { it < 0 }.mapValues { -it.value }.toMutableMap()
        val result = mutableListOf<Debt>()
        while (creditors.isNotEmpty() && debtors.isNotEmpty()) {
            val creditor = creditors.largest()
            val debtor = debtors.largest()
            val amount = minOf(creditors.getValue(creditor), debtors.getValue(debtor))
            result += Debt(debtor, creditor, amount, currency)
            creditors.reduce(creditor, amount)
            debtors.reduce(debtor, amount)
        }
        return result
    }

    private fun Map<String, Long>.largest(): String =
        entries.maxWith(compareBy<Map.Entry<String, Long>> { it.value }.thenByDescending { it.key }).key

    private fun MutableMap<String, Long>.reduce(key: String, by: Long) {
        val left = getValue(key) - by
        if (left == 0L) remove(key) else put(key, left)
    }
}

/** Balances the way the group shows them: simplified when the group has that setting on. */
fun GroupLedger.balances(): GroupBalances = BalanceCalculator.forGroup(
    expenses,
    settlements,
    simplify = if (group.simplifyDebts) DebtSimplifier::simplify else null,
)
