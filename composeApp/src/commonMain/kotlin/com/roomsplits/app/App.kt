package com.roomsplits.app

import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.data.repository.AuthState
import com.roomsplits.app.ui.navigation.AppNavHost
import com.roomsplits.app.ui.screens.SplashScreen
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun App(modifier: Modifier = Modifier, viewModel: AppViewModel = koinViewModel()) {
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    RoomSplitsTheme {
        Crossfade(targetState = authState is AuthState.Restoring, label = "splash", modifier = modifier) { restoring ->
            if (restoring) SplashScreen() else AppNavHost(signedIn = authState is AuthState.SignedIn)
        }
    }
}
