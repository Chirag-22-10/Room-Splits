package com.roomsplits.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.AuthState
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** App-wide state: restores the stored session on launch, then keeps the profile fresh. */
class AppViewModel(private val auth: AuthRepository) : ViewModel() {
    val authState: StateFlow<AuthState> = auth.state

    init {
        viewModelScope.launch {
            auth.restore()
            if (auth.state.value is AuthState.SignedIn) auth.refreshProfile()
        }
    }
}
