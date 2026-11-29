package com.roomsplits.app.ui.screens.auth

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import com.roomsplits.shared.validation.AuthValidation
import kotlinx.coroutines.launch

data class SignupState(
    val name: String = "",
    val email: String = "",
    val password: String = "",
    val nameError: String? = null,
    val emailError: String? = null,
    val passwordError: String? = null,
    val formError: String? = null,
    val submitting: Boolean = false,
) {
    val passwordStrength: Int get() = AuthValidation.passwordStrength(password)
}

sealed interface SignupIntent {
    data class NameChanged(val value: String) : SignupIntent

    data class EmailChanged(val value: String) : SignupIntent

    data class PasswordChanged(val value: String) : SignupIntent

    data object Submit : SignupIntent
}

sealed interface SignupEffect {
    data object SignedUp : SignupEffect
}

class SignupViewModel(private val auth: AuthRepository) :
    MviViewModel<SignupState, SignupIntent, SignupEffect>(SignupState()) {
    override fun onIntent(intent: SignupIntent) = when (intent) {
        is SignupIntent.NameChanged -> setState { copy(name = intent.value, nameError = null, formError = null) }

        is SignupIntent.EmailChanged -> setState { copy(email = intent.value, emailError = null, formError = null) }

        is SignupIntent.PasswordChanged -> setState {
            copy(password = intent.value, passwordError = null, formError = null)
        }

        SignupIntent.Submit -> submit()
    }

    private fun submit() {
        if (currentState.submitting) return
        setState { copy(submitting = true, formError = null) }
        viewModelScope.launch {
            val state = currentState
            when (val result = auth.signup(state.name, state.email, state.password)) {
                is AppResult.Success -> sendEffect(SignupEffect.SignedUp)
                is AppResult.Failure -> setState { withError(result.error) }
            }
            setState { copy(submitting = false) }
        }
    }
}

private fun SignupState.withError(error: AppError): SignupState = when (error) {
    is AppError.Validation -> copy(
        nameError = error.fields["name"],
        emailError = error.fields["email"],
        passwordError = error.fields["password"],
        formError = error.message.takeIf { error.fields.isEmpty() },
    )

    // A duplicate email is about the email field, so show it there.
    is AppError.Conflict -> copy(emailError = error.message)

    else -> copy(formError = error.message)
}
