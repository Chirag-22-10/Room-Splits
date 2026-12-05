package com.roomsplits.shared.split

import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class SplitMode {
    @SerialName("equal")
    EQUAL,

    @SerialName("exact")
    EXACT,

    @SerialName("percent")
    PERCENT,

    @SerialName("shares")
    SHARES,
}

/**
 * One participant's input. What [value] means depends on the mode:
 * - EQUAL: ignored (every listed member takes part equally)
 * - EXACT: the amount in minor units
 * - PERCENT: basis points, so 33.33% is 3333 and 100% is 10000
 * - SHARES: a whole number of shares (2 shares pay twice as much as 1)
 */
@Serializable
data class SplitInput(val memberId: String, val value: Long = 0)

/** A member's part of an expense, in minor units. */
@Serializable
data class Share(val memberId: String, val amount: Long)

sealed interface SplitResult {
    data class Ok(val shares: List<Share>) : SplitResult

    data class Invalid(val error: SplitError) : SplitResult
}

/** Why a split can't be computed. Each case carries what the UI needs to explain it. */
sealed interface SplitError {
    data object NoParticipants : SplitError

    data object NonPositiveTotal : SplitError

    data object TotalTooLarge : SplitError

    data class DuplicateMember(val memberId: String) : SplitError

    data class NegativeValue(val memberId: String) : SplitError

    /** EXACT amounts don't add up; [remaining] > 0 means some of the total is still unassigned. */
    data class ExactMismatch(val assigned: Long, val remaining: Long) : SplitError

    /** PERCENT values don't add up to 100% (10000 basis points). */
    data class PercentMismatch(val totalBasisPoints: Long) : SplitError

    data object NoShares : SplitError

    data object TooManyShares : SplitError
}

fun SplitError.message(currency: String): String = when (this) {
    SplitError.NoParticipants -> "Choose at least one person to split with."

    SplitError.NonPositiveTotal -> "Enter an amount greater than zero."

    SplitError.TotalTooLarge -> "That amount is too large."

    is SplitError.DuplicateMember -> "Someone is listed twice."

    is SplitError.NegativeValue -> "Amounts can't be negative."

    is SplitError.ExactMismatch -> {
        val text = MoneyFormat.display(Money(kotlin.math.abs(remaining), currency))
        if (remaining > 0) "$text left to assign." else "$text more than the total."
    }

    is SplitError.PercentMismatch -> {
        val diff = SplitEngine.PERCENT_TOTAL - totalBasisPoints
        val text = MoneyFormat.editable(kotlin.math.abs(diff), 2)
        if (diff > 0) "$text% left to assign." else "$text% over 100%."
    }

    SplitError.NoShares -> "Give at least one person a share."

    SplitError.TooManyShares -> "Use at most ${SplitEngine.MAX_SHARES} shares per person."
}

/**
 * Pure split math. Every successful result:
 * - contains exactly the members passed in, in the same order,
 * - is non-negative per member,
 * - sums to the total exactly. Minor units left over after proportional rounding go to the
 *   members with the largest remainders, ties broken by input order, so results are deterministic.
 */
object SplitEngine {
    /** 100% in basis points. */
    const val PERCENT_TOTAL = 10_000L

    const val MAX_SHARES = 1_000_000L

    fun split(total: Long, mode: SplitMode, inputs: List<SplitInput>): SplitResult {
        validateCommon(total, inputs)?.let { return SplitResult.Invalid(it) }
        val sum = inputs.sumOf { it.value }
        return when (mode) {
            SplitMode.EQUAL -> SplitResult.Ok(allocate(total, inputs.map { 1L }, inputs))

            SplitMode.EXACT -> when {
                inputs.any { it.value > Money.MAX_MINOR } || sum != total ->
                    SplitResult.Invalid(SplitError.ExactMismatch(sum, total - sum))

                else -> SplitResult.Ok(inputs.map { Share(it.memberId, it.value) })
            }

            SplitMode.PERCENT -> when {
                inputs.any { it.value > PERCENT_TOTAL } || sum != PERCENT_TOTAL ->
                    SplitResult.Invalid(SplitError.PercentMismatch(sum))

                else -> SplitResult.Ok(allocate(total, inputs.map { it.value }, inputs))
            }

            SplitMode.SHARES -> when {
                inputs.any { it.value > MAX_SHARES } -> SplitResult.Invalid(SplitError.TooManyShares)
                sum == 0L -> SplitResult.Invalid(SplitError.NoShares)
                else -> SplitResult.Ok(allocate(total, inputs.map { it.value }, inputs))
            }
        }
    }

    /** Equal split of [total] among [memberIds]. */
    fun equal(total: Long, memberIds: List<String>): SplitResult =
        split(total, SplitMode.EQUAL, memberIds.map { SplitInput(it) })

    private fun validateCommon(total: Long, inputs: List<SplitInput>): SplitError? {
        if (inputs.isEmpty()) return SplitError.NoParticipants
        if (total <= 0) return SplitError.NonPositiveTotal
        if (total > Money.MAX_MINOR) return SplitError.TotalTooLarge
        val seen = HashSet<String>()
        for (input in inputs) {
            if (!seen.add(input.memberId)) return SplitError.DuplicateMember(input.memberId)
            if (input.value < 0) return SplitError.NegativeValue(input.memberId)
        }
        return null
    }

    /**
     * Largest-remainder (Hamilton) allocation of [total] in proportion to [weights].
     * total <= 10^12 and each weight <= 10^6, so total * weight stays below 2^63.
     */
    private fun allocate(total: Long, weights: List<Long>, inputs: List<SplitInput>): List<Share> {
        val weightSum = weights.sum()
        val amounts = LongArray(weights.size) { total * weights[it] / weightSum }
        val remainders = LongArray(weights.size) { total * weights[it] % weightSum }
        var leftover = total - amounts.sum()
        val order = weights.indices
            .filter { weights[it] > 0 }
            .sortedWith(compareByDescending<Int> { remainders[it] }.thenBy { it })
        // leftover < number of positive weights, so each member gets at most one extra unit.
        var k = 0
        while (leftover > 0) {
            amounts[order[k]] += 1
            leftover--
            k++
        }
        return inputs.mapIndexed { i, input -> Share(input.memberId, amounts[i]) }
    }
}
