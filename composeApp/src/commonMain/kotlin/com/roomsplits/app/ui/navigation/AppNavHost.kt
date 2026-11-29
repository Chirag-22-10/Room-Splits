package com.roomsplits.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.roomsplits.app.ui.screens.PlaceholderScreen

@Composable
fun AppNavHost(navController: NavHostController = rememberNavController()) {
    BindPlatformNavigation(navController)

    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val selected = TopLevelDestination.entries.firstOrNull { top ->
        destination?.hierarchy?.any { it.hasRoute(top.routeClass) } == true
    }

    AdaptiveNavigationScaffold(
        showNavigation = selected != null,
        selected = selected,
        onSelect = navController::navigateToTopLevel,
    ) {
        NavHost(navController = navController, startDestination = AuthGraph) {
            navigation<AuthGraph>(startDestination = LoginRoute) {
                composable<LoginRoute> {
                    PlaceholderScreen(
                        title = "Log in",
                        primaryAction = "Continue" to { navController.navigateToMain() },
                        secondaryAction = "Create an account" to { navController.navigate(SignupRoute) },
                    )
                }
                composable<SignupRoute> {
                    PlaceholderScreen(
                        title = "Sign up",
                        onBack = navController::navigateUp,
                        primaryAction = "Create account" to { navController.navigateToMain() },
                    )
                }
            }
            navigation<MainGraph>(startDestination = GroupsRoute) {
                composable<GroupsRoute> {
                    PlaceholderScreen(
                        title = "Groups",
                        primaryAction = "Open sample group" to { navController.navigate(GroupDetailRoute("sample")) },
                    )
                }
                composable<ActivityRoute> { PlaceholderScreen(title = "Activity") }
                composable<AccountRoute> {
                    PlaceholderScreen(
                        title = "Account",
                        secondaryAction = "Log out" to { navController.navigateToAuth() },
                    )
                }
                composable<GroupDetailRoute> { entry ->
                    val route = entry.toRoute<GroupDetailRoute>()
                    PlaceholderScreen(title = "Group ${route.groupId}", onBack = navController::navigateUp)
                }
            }
        }
    }
}

fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(GroupsRoute) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

fun NavHostController.navigateToMain() {
    navigate(MainGraph) {
        popUpTo(AuthGraph) { inclusive = true }
        launchSingleTop = true
    }
}

fun NavHostController.navigateToAuth() {
    navigate(AuthGraph) {
        popUpTo(MainGraph) { inclusive = true }
        launchSingleTop = true
    }
}
