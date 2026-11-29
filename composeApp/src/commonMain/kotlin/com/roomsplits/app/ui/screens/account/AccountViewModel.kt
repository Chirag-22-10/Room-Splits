package com.roomsplits.app.ui.screens.account

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.PlatformInfo
import com.roomsplits.app.data.remote.HealthApi
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.launch

enum class ServerStatus { Checking, Online, Offline }

data class AccountState(
    val versionLabel: String,
    val serverStatus: ServerStatus = ServerStatus.Checking,
    val loggingOut: Boolean = false,
)

sealed interface AccountIntent {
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
        checkServer(announce = false)
    }

    override fun onIntent(intent: AccountIntent) = when (intent) {
        AccountIntent.CheckServer -> checkServer(announce = true)
        AccountIntent.LogOut -> logOut()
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
