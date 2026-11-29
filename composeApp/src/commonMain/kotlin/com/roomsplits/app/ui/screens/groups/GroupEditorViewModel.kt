package com.roomsplits.app.ui.screens.groups

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.api.UpdateGroupRequest
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import com.roomsplits.shared.validation.AuthValidation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class GroupEditorState(
    /** Null when creating a new group. */
    val groupId: String? = null,
    val original: Group? = null,
    val name: String = "",
    val type: GroupType = GroupType.HOME,
    val currency: String = "INR",
    val simplifyDebts: Boolean = true,
    val nameError: String? = null,
    val formError: String? = null,
    val saving: Boolean = false,
) {
    val isEditing: Boolean get() = groupId != null
}

sealed interface GroupEditorIntent {
    data class NameChanged(val value: String) : GroupEditorIntent

    data class TypeChanged(val type: GroupType) : GroupEditorIntent

    data class CurrencyChanged(val code: String) : GroupEditorIntent

    data class SimplifyDebtsChanged(val enabled: Boolean) : GroupEditorIntent

    data object Save : GroupEditorIntent
}

sealed interface GroupEditorEffect {
    data class Created(val groupId: String) : GroupEditorEffect

    data object Updated : GroupEditorEffect
}

class GroupEditorViewModel(groupId: String?, private val groups: GroupRepository, private val auth: AuthRepository) :
    MviViewModel<GroupEditorState, GroupEditorIntent, GroupEditorEffect>(GroupEditorState(groupId = groupId)) {
    init {
        if (groupId == null) {
            auth.currentUser?.let { user -> setState { copy(currency = user.defaultCurrency) } }
        } else {
            viewModelScope.launch {
                val group = groups.observeGroup(groupId).first() ?: return@launch
                setState {
                    copy(
                        original = group,
                        name = group.name,
                        type = group.type,
                        currency = group.currency,
                        simplifyDebts = group.simplifyDebts,
                    )
                }
            }
        }
    }

    override fun onIntent(intent: GroupEditorIntent) = when (intent) {
        is GroupEditorIntent.NameChanged -> setState { copy(name = intent.value, nameError = null, formError = null) }
        is GroupEditorIntent.TypeChanged -> setState { copy(type = intent.type) }
        is GroupEditorIntent.CurrencyChanged -> setState { copy(currency = intent.code) }
        is GroupEditorIntent.SimplifyDebtsChanged -> setState { copy(simplifyDebts = intent.enabled) }
        GroupEditorIntent.Save -> save()
    }

    private fun save() {
        val state = currentState
        if (state.saving) return
        setState { copy(saving = true, formError = null) }
        viewModelScope.launch {
            val original = state.original
            val result = if (state.groupId == null || original == null) {
                groups.create(state.name, state.type, state.currency)
            } else {
                groups.update(
                    state.groupId,
                    UpdateGroupRequest(
                        name = AuthValidation.normalizeName(state.name).takeIf { it != original.name },
                        type = state.type.takeIf { it != original.type },
                        currency = state.currency.takeIf { it != original.currency },
                        simplifyDebts = state.simplifyDebts.takeIf { it != original.simplifyDebts },
                    ),
                )
            }
            when (result) {
                is AppResult.Success -> sendEffect(
                    if (state.isEditing) GroupEditorEffect.Updated else GroupEditorEffect.Created(result.value.id),
                )

                is AppResult.Failure -> {
                    val error = result.error
                    val nameError = (error as? AppError.Validation)?.fields?.get("name")
                    setState { copy(nameError = nameError, formError = error.message.takeIf { nameError == null }) }
                }
            }
            setState { copy(saving = false) }
        }
    }
}
