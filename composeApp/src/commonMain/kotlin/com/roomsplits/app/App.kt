package com.roomsplits.app

import androidx.compose.runtime.Composable
import com.roomsplits.app.ui.navigation.AppNavHost
import com.roomsplits.app.ui.theme.RoomSplitsTheme

@Composable
fun App() {
    RoomSplitsTheme {
        AppNavHost()
    }
}
