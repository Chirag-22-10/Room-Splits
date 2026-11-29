package com.roomsplits.app.ui.screens.account

import androidx.lifecycle.viewModelScope
import com.roomsplits.app.PlatformInfo
import com.roomsplits.app.data.remote.HealthApi
import com.roomsplits.app.ui.mvi.MviViewModel
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.launch

enum class ServerStatus { Checking, Online, Offline }

data class AccountState(val versionLabel: String, val serverStatus: ServerStatus = ServerStatus.Checking)

sealed interface AccountIntent {
    data object CheckServer : AccountIntent
}

sealed interface AccountEffect {
    data class ShowMessage(val message: String) : AccountEffect
}

class AccountViewModel(platformInfo: PlatformInfo, private val healthApi: HealthApi) :
    MviViewModel<AccountState, AccountIntent, AccountEffect>(
        AccountState(versionLabel = "Version ${platformInfo.appVersion} · ${platformInfo.platform}"),
    ) {
    init {
        checkServer(announce = false)
    }

    override fun onIntent(intent: AccountIntent) = when (intent) {
        AccountIntent.CheckServer -> checkServer(announce = true)
    }

    private fun checkServer(announce: Boolean) {
        setState { copy(serverStatus = ServerStatus.Checking) }
        viewModelScope.launch {
            val result = healthApi.check()
            val status = if (result is AppResult.Success) ServerStatus.Online else ServerStatus.Offline
            setState { copy(serverStatus = status) }
            if (announce) {
                sendEffect(
                    AccountEffect.ShowMessage(
                        if (status ==
                            ServerStatus.Online
                        ) {
                            "Server is online"
                        } else {
                            (result as AppResult.Failure).error.message
                        },
                    ),
                )
            }
        }
    }
}
