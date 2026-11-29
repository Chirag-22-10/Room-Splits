package com.roomsplits.shared.model

import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class User(
    val id: String,
    val name: String,
    val email: String,
    /** ISO-4217 code used for new groups and totals, e.g. "INR". */
    val defaultCurrency: String,
    val createdAt: Instant,
)
