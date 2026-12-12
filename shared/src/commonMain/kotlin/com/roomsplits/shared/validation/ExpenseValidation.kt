package com.roomsplits.shared.validation

import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import com.roomsplits.shared.split.SplitEngine
import com.roomsplits.shared.split.SplitResult
import com.roomsplits.shared.split.message

sealed interface ExpenseCheck {
    /** The request is valid; [splits] carries each member's computed amount. */
    data class Valid(val splits: List<ExpenseSplit>) : ExpenseCheck

    /** Field key ("description", "amount", "currency", "payers", "splits", "notes") to message. */
    data class Invalid(val fields: Map<String, String>) : ExpenseCheck
}

/** The rules for an expense, run by the app before saving and by the server before storing. */
object ExpenseValidation {
    const val DESCRIPTION_MAX = 100
    const val NOTES_MAX = 500

    fun normalizeDescription(text: String): String = text.trim().replace(Regex("\\s+"), " ")

    fun descriptionError(text: String): String? {
        val value = normalizeDescription(text)
        return when {
            value.isEmpty() -> "Add a description."
            value.length > DESCRIPTION_MAX -> "Keep it under $DESCRIPTION_MAX characters."
            else -> null
        }
    }

    fun amountError(amount: Long): String? = when {
        amount <= 0 -> "Enter an amount greater than zero."
        amount > Money.MAX_MINOR -> "That amount is too large."
        else -> null
    }

    /** Payers must be group members, listed once, and together paid exactly [total]. */
    fun payersError(payers: List<Payment>, total: Long, currency: String, memberIds: Set<String>): String? {
        if (payers.isEmpty()) return "Choose who paid."
        if (payers.any { it.memberId !in memberIds }) return "Someone who paid isn't in this group."
        if (payers.map { it.memberId }.toSet().size != payers.size) return "Someone is listed twice."
        if (payers.any { it.amount < 0 }) return "Amounts can't be negative."
        val paid = payers.sumOf { it.amount }
        if (paid != total) {
            val diff = MoneyFormat.display(Money(kotlin.math.abs(total - paid), currency))
            val short = paid < total
            return if (short) "$diff of the total still needs a payer." else "Payments are $diff more than the total."
        }
        return null
    }

    fun check(request: ExpenseRequest, memberIds: Set<String>): ExpenseCheck {
        val errors = buildMap {
            descriptionError(request.description)?.let { put("description", it) }
            amountError(request.amount)?.let { put("amount", it) }
            AuthValidation.currencyError(request.currency)?.let { put("currency", it) }
            val notesLength = request.notes?.trim()?.length ?: 0
            if (notesLength > NOTES_MAX) put("notes", "Keep notes under $NOTES_MAX characters.")
        }.toMutableMap()
        if ("amount" in errors || "currency" in errors) return ExpenseCheck.Invalid(errors)

        val currency = request.currency.uppercase()
        payersError(request.payers, request.amount, currency, memberIds)?.let { errors["payers"] = it }

        val splits = if (request.splits.any { it.memberId !in memberIds }) {
            errors["splits"] = "Someone in the split isn't in this group."
            null
        } else {
            when (val result = SplitEngine.split(request.amount, request.splitMode, request.splits)) {
                is SplitResult.Ok -> result.shares.zip(request.splits) { share, input ->
                    ExpenseSplit(share.memberId, input.value, share.amount)
                }

                is SplitResult.Invalid -> {
                    errors["splits"] = result.error.message(currency)
                    null
                }
            }
        }
        return if (errors.isEmpty() && splits != null) ExpenseCheck.Valid(splits) else ExpenseCheck.Invalid(errors)
    }
}
