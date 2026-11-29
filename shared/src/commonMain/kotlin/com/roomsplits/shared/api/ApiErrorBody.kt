package com.roomsplits.shared.api

import kotlinx.serialization.Serializable

/** JSON body the server returns for every non-2xx response. */
@Serializable
data class ApiErrorBody(val code: String, val message: String, val fields: Map<String, String> = emptyMap())

object ApiErrorCode {
    const val VALIDATION = "validation"
    const val UNAUTHORIZED = "unauthorized"
    const val FORBIDDEN = "forbidden"
    const val NOT_FOUND = "not_found"
    const val CONFLICT = "conflict"
    const val RATE_LIMITED = "rate_limited"
    const val INTERNAL = "internal"
}
