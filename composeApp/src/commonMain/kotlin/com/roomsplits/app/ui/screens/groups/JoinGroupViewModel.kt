package com.roomsplits.app.ui.screens.groups

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.api.InvitePreview
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import com.roomsplits.shared.validation.InviteCodes
import kotlinx.coroutines.launch

data class JoinGroupState(
    val code: String = "",
    val preview: InvitePreview? = null,
    val error: String? = null,
    val looking: Boolean = false,
    val joining: Boolean = false,
)

sealed interface JoinGroupIntent {
    data class CodeChanged(val value: String) : JoinGroupIntent

    data object Lookup : JoinGroupIntent

    data object Join : JoinGroupIntent
}

sealed interface JoinGroupEffect {
    data class OpenGroup(val groupId: String) : JoinGroupEffect
}

class JoinGroupViewModel(initialCode: String?, private val groups: GroupRepository) :
    MviViewModel<JoinGroupState, JoinGroupIntent, JoinGroupEffect>(
        JoinGroupState(code = initialCode?.let(InviteCodes::format).orEmpty()),
    ) {
    init {
        if (initialCode != null) lookup()
    }

    override fun onIntent(intent: JoinGroupIntent) = when (intent) {
        is JoinGroupIntent.CodeChanged -> setState {
            copy(code = intent.value.uppercase(), preview = null, error = null)
        }

        JoinGroupIntent.Lookup -> lookup()

        JoinGroupIntent.Join -> join()
    }

    private fun lookup() {
        if (currentState.looking) return
        setState { copy(looking = true, error = null, preview = null) }
        viewModelScope.launch {
            when (val result = groups.previewInvite(currentState.code)) {
                is AppResult.Success -> setState { copy(looking = false, preview = result.value) }

                is AppResult.Failure -> {
                    val message = (result.error as? AppError.Validation)?.fields?.get("code") ?: result.error.message
                    setState { copy(looking = false, error = message) }
                }
            }
        }
    }

    private fun join() {
        val preview = currentState.preview ?: return
        if (currentState.joining) return
        setState { copy(joining = true, error = null) }
        viewModelScope.launch {
            when (val result = groups.join(preview.code)) {
                is AppResult.Success -> sendEffect(JoinGroupEffect.OpenGroup(result.value.id))
                is AppResult.Failure -> setState { copy(error = result.error.message) }
            }
            setState { copy(joining = false) }
        }
    }
}
