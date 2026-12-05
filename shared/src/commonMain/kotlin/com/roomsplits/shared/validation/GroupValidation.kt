package com.roomsplits.shared.validation

import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.UpdateGroupRequest
import com.roomsplits.shared.model.GroupType

object GroupValidation {
    const val NAME_MAX = 50
    const val MEMBERS_MAX = 50

    fun nameError(name: String): String? {
        val value = AuthValidation.normalizeName(name)
        return when {
            value.isEmpty() -> "Give the group a name."
            value.length > NAME_MAX -> "Keep the name under $NAME_MAX characters."
            else -> null
        }
    }

    fun createErrors(request: CreateGroupRequest): Map<String, String> = buildMap {
        nameError(request.name)?.let { put("name", it) }
        if (request.type == GroupType.DIRECT) put("type", "Add a friend to split one-to-one.")
        AuthValidation.currencyError(request.currency)?.let { put("currency", it) }
    }

    fun updateErrors(request: UpdateGroupRequest): Map<String, String> = buildMap {
        request.name?.let(::nameError)?.let { put("name", it) }
        request.currency?.let(AuthValidation::currencyError)?.let { put("currency", it) }
    }

    fun addMemberErrors(request: AddMemberRequest): Map<String, String> = buildMap {
        val name = request.name?.takeIf { it.isNotBlank() }
        val email = request.email?.takeIf { it.isNotBlank() }
        when {
            name == null && email == null -> put("name", "Enter a name or an email.")

            else -> {
                name?.let(AuthValidation::nameError)?.let { put("name", it) }
                email?.let(AuthValidation::emailError)?.let { put("email", it) }
            }
        }
    }
}
