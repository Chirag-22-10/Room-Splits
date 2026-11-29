package com.roomsplits.app.ui.screens.auth

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.launch

data class LoginState(
    val email: String = "",
    val password: String = "",
    val emailError: String? = null,
    val passwordError: String? = null,
    val formError: String? = null,
    val submitting: Boolean = false,
)

sealed interface LoginIntent {
    data class EmailChanged(val value: String) : LoginIntent

    data class PasswordChanged(val value: String) : LoginIntent

    data object Submit : LoginIntent
}

sealed interface LoginEffect {
    data object LoggedIn : LoginEffect
}

class LoginViewModel(private val auth: AuthRepository) :
    MviViewModel<LoginState, LoginIntent, LoginEffect>(LoginState()) {
    override fun onIntent(intent: LoginIntent) = when (intent) {
        is LoginIntent.EmailChanged -> setState { copy(email = intent.value, emailError = null, formError = null) }

        is LoginIntent.PasswordChanged -> setState {
            copy(password = intent.value, passwordError = null, formError = null)
        }

        LoginIntent.Submit -> submit()
    }

    private fun submit() {
        if (currentState.submitting) return
        setState { copy(submitting = true, formError = null) }
        viewModelScope.launch {
            when (val result = auth.login(currentState.email, currentState.password)) {
                is AppResult.Success -> sendEffect(LoginEffect.LoggedIn)
                is AppResult.Failure -> setState { withError(result.error) }
            }
            setState { copy(submitting = false) }
        }
    }
}

private fun LoginState.withError(error: AppError): LoginState = when (error) {
    is AppError.Validation -> copy(
        emailError = error.fields["email"],
        passwordError = error.fields["password"],
        formError = error.message.takeIf { error.fields.isEmpty() },
    )

    else -> copy(formError = error.message)
}
