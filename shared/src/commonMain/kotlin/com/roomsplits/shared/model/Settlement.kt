package com.roomsplits.shared.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** A payment between two members that pays off (part of) a debt: [fromMemberId] paid [toMemberId]. */
@Serializable
data class Settlement(
    val id: String,
    val groupId: String,
    val fromMemberId: String,
    val toMemberId: String,
    val amount: Long,
    val currency: String,
    val date: LocalDate,
    val note: String? = null,
    /** How it was paid, e.g. "UPI" or "Cash". Free text, optional. */
    val method: String? = null,
    val createdBy: String,
    val createdAt: Instant,
    val updatedAt: Instant,
)
