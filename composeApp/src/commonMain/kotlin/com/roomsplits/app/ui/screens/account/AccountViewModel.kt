package com.roomsplits.app.ui.screens.account

import androidx.lifecycle.ViewModel
import com.roomsplits.app.PlatformInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AccountUiState(val versionLabel: String)

class AccountViewModel(platformInfo: PlatformInfo) : ViewModel() {
    private val _state = MutableStateFlow(
        AccountUiState(versionLabel = "Version ${platformInfo.appVersion} · ${platformInfo.platform}"),
    )
    val state: StateFlow<AccountUiState> = _state.asStateFlow()
}
