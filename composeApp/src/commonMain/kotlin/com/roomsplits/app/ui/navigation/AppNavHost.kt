package com.roomsplits.app.ui.navigation

import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.roomsplits.app.platform.DeepLinks
import com.roomsplits.app.ui.screens.account.AccountScreen
import com.roomsplits.app.ui.screens.activity.ActivityScreen
import com.roomsplits.app.ui.screens.auth.LoginScreen
import com.roomsplits.app.ui.screens.auth.SignupScreen
import com.roomsplits.app.ui.screens.expenses.ExpenseDetailScreen
import com.roomsplits.app.ui.screens.expenses.ExpenseEditorScreen
import com.roomsplits.app.ui.screens.friends.FriendDetailScreen
import com.roomsplits.app.ui.screens.friends.FriendsScreen
import com.roomsplits.app.ui.screens.groups.GroupDetailScreen
import com.roomsplits.app.ui.screens.groups.GroupEditorScreen
import com.roomsplits.app.ui.screens.groups.GroupsScreen
import com.roomsplits.app.ui.screens.groups.JoinGroupScreen
import com.roomsplits.app.ui.screens.people.AddPeopleScreen
import com.roomsplits.app.ui.screens.settle.SettleUpPrefill
import com.roomsplits.app.ui.screens.settle.SettleUpScreen
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.model.Expense

/**
 * Signed-out and signed-in users get separate navigation hosts. When the session changes the whole
 * host is swapped, so no back stack (and no screen state) survives a login or logout.
 */
@Composable
fun AppNavHost(signedIn: Boolean, modifier: Modifier = Modifier) {
    Crossfade(targetState = signedIn, label = "session", modifier = modifier) { isSignedIn ->
        if (isSignedIn) MainNavHost() else AuthNavHost()
    }
}

@Composable
private fun AuthNavHost(navController: NavHostController = rememberNavController()) {
    BindPlatformNavigation(navController)
    NavHost(navController = navController, startDestination = LoginRoute) {
        composable<LoginRoute> {
            LoginScreen(onCreateAccount = { navController.navigate(SignupRoute) })
        }
        composable<SignupRoute> {
            SignupScreen(onBackToLogin = navController::navigateUp)
        }
    }
}

@Composable
private fun MainNavHost(navController: NavHostController = rememberNavController()) {
    BindPlatformNavigation(navController)

    // Invite links opened before (or while) signing in are handled once the app is ready.
    val pendingJoinCode by DeepLinks.pendingJoinCode.collectAsState()
    LaunchedEffect(pendingJoinCode) {
        pendingJoinCode?.let { code ->
            DeepLinks.consumeJoinCode()
            navController.navigate(JoinGroupRoute(code))
        }
    }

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
        NavHost(navController = navController, startDestination = GroupsRoute) {
            composable<GroupsRoute> {
                GroupsScreen(
                    onOpenGroup = { navController.navigate(GroupDetailRoute(it)) },
                    onCreateGroup = { navController.navigate(GroupEditorRoute()) },
                    onJoinGroup = { navController.navigate(JoinGroupRoute()) },
                )
            }
            composable<GroupEditorRoute> { entry ->
                GroupEditorScreen(
                    groupId = entry.toRoute<GroupEditorRoute>().groupId,
                    onOpenGroup = { id ->
                        navController.navigate(GroupDetailRoute(id)) { popUpTo<GroupEditorRoute> { inclusive = true } }
                    },
                    onDone = navController::navigateUp,
                )
            }
            composable<FriendsRoute> { entry ->
                val message by entry.savedStateHandle.getStateFlow<String?>(MESSAGE_KEY, null).collectAsState()
                FriendsScreen(
                    onOpenFriend = { key -> navController.navigate(FriendDetailRoute(key)) },
                    onAddFriends = { navController.navigate(AddPeopleRoute()) },
                    message = message,
                    onConsumeMessage = { entry.savedStateHandle[MESSAGE_KEY] = null },
                )
            }
            composable<AddPeopleRoute> { entry ->
                AddPeopleScreen(
                    groupId = entry.toRoute<AddPeopleRoute>().groupId,
                    onClose = { message ->
                        message?.let { navController.previousBackStackEntry?.savedStateHandle?.set(MESSAGE_KEY, it) }
                        navController.navigateUp()
                    },
                    onOpenFriend = { key, _ ->
                        navController.navigate(FriendDetailRoute(key)) { popUpTo<AddPeopleRoute> { inclusive = true } }
                    },
                )
            }
            composable<FriendDetailRoute> { entry ->
                FriendDetailScreen(
                    friendKey = entry.toRoute<FriendDetailRoute>().key,
                    onBack = navController::navigateUp,
                    onOpenGroup = { navController.navigate(GroupDetailRoute(it)) },
                    onAddExpense = { navController.navigate(ExpenseEditorRoute(it)) },
                    onSettle = { groupId, debt ->
                        navController.navigate(SettleUpRoute(groupId, debt.from, debt.to, debt.amount, debt.currency))
                    },
                )
            }
            composable<ActivityRoute> {
                ActivityScreen(
                    onOpenGroup = { navController.navigate(GroupDetailRoute(it)) },
                    onOpenExpense = { groupId, expenseId ->
                        navController.navigate(ExpenseDetailRoute(groupId, expenseId))
                    },
                )
            }
            composable<AccountRoute> { AccountScreen() }
            composable<GroupDetailRoute> { entry ->
                val groupId = entry.toRoute<GroupDetailRoute>().groupId
                val message by entry.savedStateHandle.getStateFlow<String?>(MESSAGE_KEY, null).collectAsState()
                val deleted by entry.savedStateHandle.getStateFlow<String?>(DELETED_EXPENSE_KEY, null).collectAsState()
                GroupDetailScreen(
                    groupId = groupId,
                    onBack = navController::navigateUp,
                    onEdit = { navController.navigate(GroupEditorRoute(groupId)) },
                    onAddExpense = { navController.navigate(ExpenseEditorRoute(groupId)) },
                    message = message,
                    onConsumeMessage = { entry.savedStateHandle[MESSAGE_KEY] = null },
                    deletedExpense = deleted?.let {
                        runCatching { AppJson.decodeFromString(Expense.serializer(), it) }.getOrNull()
                    },
                    onConsumeDeletedExpense = { entry.savedStateHandle[DELETED_EXPENSE_KEY] = null },
                    onOpenExpense = { navController.navigate(ExpenseDetailRoute(groupId, it)) },
                    onAddPeople = { navController.navigate(AddPeopleRoute(groupId)) },
                    onSettle = { debt ->
                        navController.navigate(
                            debt?.let { SettleUpRoute(groupId, it.from, it.to, it.amount, it.currency) }
                                ?: SettleUpRoute(groupId),
                        )
                    },
                )
            }
            composable<JoinGroupRoute> { entry ->
                JoinGroupScreen(
                    code = entry.toRoute<JoinGroupRoute>().code,
                    onBack = navController::navigateUp,
                    onOpenGroup = { id ->
                        navController.navigate(GroupDetailRoute(id)) { popUpTo<JoinGroupRoute> { inclusive = true } }
                    },
                )
            }
            composable<SettleUpRoute> { entry ->
                val route = entry.toRoute<SettleUpRoute>()
                SettleUpScreen(
                    groupId = route.groupId,
                    prefill = SettleUpPrefill(route.fromMemberId, route.toMemberId, route.amount, route.currency),
                    onClose = { message ->
                        message?.let { navController.previousBackStackEntry?.savedStateHandle?.set(MESSAGE_KEY, it) }
                        navController.navigateUp()
                    },
                )
            }
            composable<ExpenseDetailRoute> { entry ->
                val route = entry.toRoute<ExpenseDetailRoute>()
                ExpenseDetailScreen(
                    groupId = route.groupId,
                    expenseId = route.expenseId,
                    onBack = navController::navigateUp,
                    onEdit = { navController.navigate(ExpenseEditorRoute(route.groupId, route.expenseId)) },
                    onDelete = { expense ->
                        // The group screen below offers the undo.
                        navController.previousBackStackEntry?.savedStateHandle?.set(
                            DELETED_EXPENSE_KEY,
                            AppJson.encodeToString(Expense.serializer(), expense),
                        )
                        navController.navigateUp()
                    },
                )
            }
            composable<ExpenseEditorRoute> { entry ->
                val route = entry.toRoute<ExpenseEditorRoute>()
                ExpenseEditorScreen(
                    groupId = route.groupId,
                    expenseId = route.expenseId,
                    onClose = { savedOffline ->
                        if (savedOffline == true) {
                            navController.previousBackStackEntry?.savedStateHandle?.set(
                                MESSAGE_KEY,
                                "Saved on this device. It'll sync when you're back online.",
                            )
                        }
                        navController.navigateUp()
                    },
                )
            }
        }
    }
}

/** Saved-state key for a one-off message a screen leaves for the one below it. */
private const val MESSAGE_KEY = "message"

/** Saved-state key for an expense just deleted on the expense screen, as JSON, so the group can offer undo. */
private const val DELETED_EXPENSE_KEY = "deletedExpense"

fun NavHostController.navigateToTopLevel(destination: TopLevelDestination) {
    navigate(destination.route) {
        popUpTo(GroupsRoute) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
