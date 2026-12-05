package com.roomsplits.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.AuthState
import com.roomsplits.app.data.sync.SyncScheduler
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * App-wide state: restores the stored session on launch, keeps the profile fresh, and runs the sync worker
 * for as long as someone is signed in (it stops by itself on logout).
 */
class AppViewModel(private val auth: AuthRepository, private val sync: SyncScheduler? = null) : ViewModel() {
    val authState: StateFlow<AuthState> = auth.state

    init {
        viewModelScope.launch {
            auth.restore()
            if (auth.state.value is AuthState.SignedIn) auth.refreshProfile()
        }
        sync?.let { worker ->
            viewModelScope.launch {
                auth.state.collectLatest { state -> if (state is AuthState.SignedIn) worker.run() }
            }
        }
    }
}
