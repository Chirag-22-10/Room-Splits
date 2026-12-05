package com.roomsplits.app.ui.screens.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.domain.Friend
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.AppTextField
import com.roomsplits.app.ui.components.Avatar
import com.roomsplits.app.ui.components.EmptyState
import com.roomsplits.app.ui.components.ErrorBanner
import com.roomsplits.app.ui.format.Standing
import com.roomsplits.app.ui.format.formatAmounts
import com.roomsplits.app.ui.format.standingOf
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.screens.groups.AddMemberForm
import com.roomsplits.app.ui.theme.amountTypography
import com.roomsplits.app.ui.theme.extendedColors
import com.roomsplits.app.ui.theme.spacing
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun FriendsScreen(
    onOpenFriend: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FriendsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is FriendsEffect.OpenFriend -> onOpenFriend(effect.key)
            is FriendsEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
        }
    }
    FriendsContent(state, viewModel::onIntent, onOpenFriend, snackbarHostState, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendsContent(
    state: FriendsState,
    onIntent: (FriendsIntent) -> Unit,
    onOpenFriend: (String) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text("Friends") }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (state.friends.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = { onIntent(FriendsIntent.OpenAddFriend) },
                    icon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null) },
                    text = { Text("Add friend") },
                )
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = { onIntent(FriendsIntent.Refresh) },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                state.friends.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Outlined.People,
                        title = "No friends yet",
                        message = "Add a friend to split one-to-one, outside any group. " +
                            "People in your groups show up here too.",
                        action = "Add a friend" to { onIntent(FriendsIntent.OpenAddFriend) },
                    )
                }

                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
                        contentPadding = PaddingValues(
                            start = MaterialTheme.spacing.screen,
                            end = MaterialTheme.spacing.screen,
                            top = MaterialTheme.spacing.sm,
                            bottom = MaterialTheme.spacing.xxxl * 2,
                        ),
                        modifier = Modifier.widthIn(max = MaterialTheme.spacing.maxContentWidth).fillMaxSize(),
                    ) {
                        items(state.friends, key = {
                            it.key
                        }) { friend -> FriendRow(friend, onClick = { onOpenFriend(friend.key) }) }
                    }
                }
            }
        }
    }
    state.addFriend?.let { AddFriendDialog(it, onIntent) }
}

@Composable
private fun FriendRow(friend: Friend, onClick: () -> Unit) {
    AppCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
            modifier = Modifier.padding(MaterialTheme.spacing.lg),
        ) {
            Avatar(friend.name)
            Column(Modifier.weight(1f)) {
                Text(
                    friend.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    friend.email ?: if (friend.hasAccount) "" else "Not on Room Splits yet",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BalanceLabel(friend.amounts)
        }
    }
}

/** "owes you ₹500.00" / "you owe ₹200.00" / "settled up", from your side. */
@Composable
fun BalanceLabel(amounts: Map<String, Long>, modifier: Modifier = Modifier) {
    val standing = standingOf(amounts)
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(
            when (standing) {
                Standing.Owed -> "owes you"
                Standing.Owes -> "you owe"
                Standing.Settled -> "settled up"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (standing != Standing.Settled) {
            val shown = amounts.filterValues { if (standing == Standing.Owed) it > 0 else it < 0 }
            Text(
                formatAmounts(shown),
                style = MaterialTheme.amountTypography.small,
                color = if (standing ==
                    Standing.Owed
                ) {
                    MaterialTheme.extendedColors.positive
                } else {
                    MaterialTheme.extendedColors.negative
                },
            )
        }
    }
}

@Composable
private fun AddFriendDialog(form: AddMemberForm, onIntent: (FriendsIntent) -> Unit) {
    AlertDialog(
        onDismissRequest = { onIntent(FriendsIntent.DismissAddFriend) },
        title = { Text("Add a friend") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
                Text(
                    "Split with one person outside any group. If they use Room Splits, their email connects you.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ErrorBanner(form.formError)
                AppTextField(
                    value = form.name,
                    onValueChange = { onIntent(FriendsIntent.NameChanged(it)) },
                    label = "Name",
                    error = form.nameError,
                    enabled = !form.saving,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Next,
                    ),
                )
                AppTextField(
                    value = form.email,
                    onValueChange = { onIntent(FriendsIntent.EmailChanged(it)) },
                    label = "Email (optional)",
                    error = form.emailError,
                    enabled = !form.saving,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onIntent(FriendsIntent.SubmitAddFriend) }),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onIntent(FriendsIntent.SubmitAddFriend) }, enabled = !form.saving) {
                Text(if (form.saving) "Adding…" else "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = {
                onIntent(FriendsIntent.DismissAddFriend)
            }, enabled = !form.saving) { Text("Cancel") }
        },
    )
}
