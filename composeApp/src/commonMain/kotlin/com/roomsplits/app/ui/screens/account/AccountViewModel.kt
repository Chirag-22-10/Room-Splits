package com.roomsplits.app.ui.screens.account

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.PlatformInfo
import com.roomsplits.app.data.remote.HealthApi
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.AuthState
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.model.User
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import com.roomsplits.shared.validation.AuthValidation
import kotlinx.coroutines.launch

enum class ServerStatus { Checking, Online, Offline }

data class AccountState(
    val versionLabel: String,
    val user: User? = null,
    val name: String = "",
    val currency: String = "INR",
    val nameError: String? = null,
    val saving: Boolean = false,
    val serverStatus: ServerStatus = ServerStatus.Checking,
    val loggingOut: Boolean = false,
) {
    /** Save is offered only when the form differs from what's stored. */
    val dirty: Boolean
        get() = user != null && (AuthValidation.normalizeName(name) != user.name || currency != user.defaultCurrency)
}

sealed interface AccountIntent {
    data class NameChanged(val value: String) : AccountIntent

    data class CurrencyChanged(val code: String) : AccountIntent

    data object Save : AccountIntent

    data object CheckServer : AccountIntent

    data object LogOut : AccountIntent
}

sealed interface AccountEffect {
    data class ShowMessage(val message: String) : AccountEffect
}

class AccountViewModel(
    platformInfo: PlatformInfo,
    private val healthApi: HealthApi,
    private val auth: AuthRepository,
) : MviViewModel<AccountState, AccountIntent, AccountEffect>(
    AccountState(versionLabel = "Version ${platformInfo.appVersion} · ${platformInfo.platform}"),
) {
    init {
        viewModelScope.launch {
            auth.state.collect { state ->
                val user = (state as? AuthState.SignedIn)?.user ?: return@collect
                // Keep unsaved edits; otherwise follow the stored profile (e.g. refreshed from another device).
                setState {
                    if (dirty) {
                        copy(
                            user = user,
                        )
                    } else {
                        copy(user = user, name = user.name, currency = user.defaultCurrency)
                    }
                }
            }
        }
        checkServer(announce = false)
    }

    override fun onIntent(intent: AccountIntent) = when (intent) {
        is AccountIntent.NameChanged -> setState { copy(name = intent.value, nameError = null) }
        is AccountIntent.CurrencyChanged -> setState { copy(currency = intent.code) }
        AccountIntent.Save -> save()
        AccountIntent.CheckServer -> checkServer(announce = true)
        AccountIntent.LogOut -> logOut()
    }

    private fun save() {
        val state = currentState
        val user = state.user ?: return
        if (state.saving || !state.dirty) return
        setState { copy(saving = true) }
        viewModelScope.launch {
            val result = auth.updateProfile(
                name = state.name.takeIf { AuthValidation.normalizeName(it) != user.name },
                defaultCurrency = state.currency.takeIf { it != user.defaultCurrency },
            )
            when (result) {
                is AppResult.Success -> {
                    setState { copy(saving = false, name = result.value.name, currency = result.value.defaultCurrency) }
                    sendEffect(AccountEffect.ShowMessage("Profile saved"))
                }

                is AppResult.Failure -> {
                    val nameError = (result.error as? AppError.Validation)?.fields?.get("name")
                    setState { copy(saving = false, nameError = nameError) }
                    // A name problem is shown on the field; anything else (offline, server) as a snackbar.
                    if (nameError == null) sendEffect(AccountEffect.ShowMessage(result.error.message))
                }
            }
        }
    }

    private fun logOut() {
        if (currentState.loggingOut) return
        setState { copy(loggingOut = true) }
        // The auth state flips to SignedOut and the app navigates to login on its own.
        viewModelScope.launch { auth.logout() }
    }

    private fun checkServer(announce: Boolean) {
        setState { copy(serverStatus = ServerStatus.Checking) }
        viewModelScope.launch {
            val result = healthApi.check()
            val online = result is AppResult.Success
            setState { copy(serverStatus = if (online) ServerStatus.Online else ServerStatus.Offline) }
            if (!announce) return@launch
            val message = when (result) {
                is AppResult.Success -> "Server is online"
                is AppResult.Failure -> result.error.message
            }
            sendEffect(AccountEffect.ShowMessage(message))
        }
    }
}
