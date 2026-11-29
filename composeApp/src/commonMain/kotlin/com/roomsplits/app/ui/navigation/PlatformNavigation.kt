package com.roomsplits.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController

/** Hooks platform history (the browser address bar on Web) into the nav controller. */
@Composable
expect fun BindPlatformNavigation(navController: NavHostController)
