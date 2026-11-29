package com.roomsplits.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.ExperimentalBrowserHistoryApi
import androidx.navigation.NavHostController
import androidx.navigation.bindToBrowserNavigation

@OptIn(ExperimentalBrowserHistoryApi::class)
@Composable
actual fun BindPlatformNavigation(navController: NavHostController) {
    LaunchedEffect(navController) { navController.bindToBrowserNavigation() }
}
