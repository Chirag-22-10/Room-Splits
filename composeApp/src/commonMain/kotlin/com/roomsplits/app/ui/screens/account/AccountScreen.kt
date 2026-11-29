package com.roomsplits.app.ui.screens.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.screens.PlaceholderScreen
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AccountScreen(
    onLogOut: () -> Unit,
    viewModel: AccountViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val server = when (state.serverStatus) {
        ServerStatus.Checking -> "Checking server…"
        ServerStatus.Online -> "Server online"
        ServerStatus.Offline -> "Server unreachable"
    }
    PlaceholderScreen(
        title = "Account",
        message = "${state.versionLabel}\n$server",
        primaryAction = "Check server again" to viewModel::checkServer,
        secondaryAction = "Log out" to onLogOut,
    )
}
