package com.roomsplits.shared.validation

import com.roomsplits.shared.api.SettlementRequest

object SettlementValidation {
    const val NOTE_MAX = 200
    const val METHOD_MAX = 30

    /** Field key ("from", "to", "amount", "currency", "note", "method") to message; empty when valid. */
    fun errors(request: SettlementRequest, memberIds: Set<String>): Map<String, String> = buildMap {
        when {
            request.fromMemberId !in memberIds -> put("from", "Choose who paid.")
            request.toMemberId !in memberIds -> put("to", "Choose who was paid.")
            request.fromMemberId == request.toMemberId -> put("to", "Someone can't pay themselves.")
        }
        ExpenseValidation.amountError(request.amount)?.let { put("amount", it) }
        AuthValidation.currencyError(request.currency)?.let { put("currency", it) }
        if ((request.note?.trim()?.length ?: 0) > NOTE_MAX) put("note", "Keep the note under $NOTE_MAX characters.")
        if ((request.method?.trim()?.length ?: 0) > METHOD_MAX) put("method", "Keep this under $METHOD_MAX characters.")
    }
}
