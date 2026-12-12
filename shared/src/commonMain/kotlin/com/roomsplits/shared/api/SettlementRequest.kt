package com.roomsplits.shared.api

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** Records that [fromMemberId] paid [toMemberId]. [id] comes from the client so retries don't duplicate. */
@Serializable
data class SettlementRequest(
    val id: String,
    val fromMemberId: String,
    val toMemberId: String,
    val amount: Long,
    val currency: String,
    val date: LocalDate,
    val note: String? = null,
    val method: String? = null,
)
