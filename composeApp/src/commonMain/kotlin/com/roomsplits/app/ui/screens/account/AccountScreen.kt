package com.roomsplits.app.ui.screens.account

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.screens.PlaceholderScreen
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AccountScreen(modifier: Modifier = Modifier, viewModel: AccountViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is AccountEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
        }
    }

    val server = when (state.serverStatus) {
        ServerStatus.Checking -> "Checking server…"
        ServerStatus.Online -> "Server online"
        ServerStatus.Offline -> "Server unreachable"
    }
    PlaceholderScreen(
        title = "Account",
        message = "${state.versionLabel}\n$server",
        snackbarHostState = snackbarHostState,
        primaryAction = "Check server again" to { viewModel.onIntent(AccountIntent.CheckServer) },
        secondaryAction = "Log out" to { viewModel.onIntent(AccountIntent.LogOut) },
        modifier = modifier,
    )
}
