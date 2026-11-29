package com.roomsplits.app.ui.screens.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roomsplits.app.PlatformInfo
import com.roomsplits.app.data.remote.HealthApi
import com.roomsplits.shared.result.AppResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ServerStatus { Checking, Online, Offline }

data class AccountUiState(
    val versionLabel: String,
    val serverStatus: ServerStatus = ServerStatus.Checking,
)

class AccountViewModel(
    platformInfo: PlatformInfo,
    private val healthApi: HealthApi,
) : ViewModel() {
    private val _state = MutableStateFlow(
        AccountUiState(versionLabel = "Version ${platformInfo.appVersion} · ${platformInfo.platform}"),
    )
    val state: StateFlow<AccountUiState> = _state.asStateFlow()

    init {
        checkServer()
    }

    fun checkServer() {
        _state.update { it.copy(serverStatus = ServerStatus.Checking) }
        viewModelScope.launch {
            val status = if (healthApi.check() is AppResult.Success) ServerStatus.Online else ServerStatus.Offline
            _state.update { it.copy(serverStatus = status) }
        }
    }
}
