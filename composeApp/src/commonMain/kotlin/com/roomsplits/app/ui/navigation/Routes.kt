package com.roomsplits.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

@Serializable data object LoginRoute

@Serializable data object SignupRoute

@Serializable data object GroupsRoute

@Serializable data object FriendsRoute

/** [key] is the friend's user id, or "member:<id>" for someone without an account. */
@Serializable data class FriendDetailRoute(val key: String)

@Serializable data object ActivityRoute

@Serializable data object AccountRoute

/** Creates a group when [groupId] is null, otherwise edits it. */
@Serializable data class GroupEditorRoute(val groupId: String? = null)

@Serializable data class GroupDetailRoute(val groupId: String)

/** Adds people to [groupId], or friends for one-to-one splitting when it's null. */
@Serializable data class AddPeopleRoute(val groupId: String? = null)

/** Joins a group by invite; [code] is prefilled when opened from a link. */
@Serializable data class JoinGroupRoute(val code: String? = null)

@Serializable data class ExpenseDetailRoute(val groupId: String, val expenseId: String)

/** Records a payment in [groupId], prefilled from a suggested debt when the fields are set. */
@Serializable
data class SettleUpRoute(
    val groupId: String,
    val fromMemberId: String? = null,
    val toMemberId: String? = null,
    val amount: Long? = null,
    val currency: String? = null,
)

/** Adds an expense to [groupId], or edits [expenseId] when set. */
@Serializable data class ExpenseEditorRoute(val groupId: String, val expenseId: String? = null)

enum class TopLevelDestination(
    val label: String,
    val route: Any,
    val routeClass: KClass<*>,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    Groups("Groups", GroupsRoute, GroupsRoute::class, Icons.Outlined.Groups, Icons.Filled.Groups),
    Friends("Friends", FriendsRoute, FriendsRoute::class, Icons.Outlined.Person, Icons.Filled.Person),
    Activity("Activity", ActivityRoute, ActivityRoute::class, Icons.Outlined.Timeline, Icons.Filled.Timeline),
    Account("Account", AccountRoute, AccountRoute::class, Icons.Outlined.AccountCircle, Icons.Filled.AccountCircle),
}
