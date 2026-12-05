package com.roomsplits.app.ui.screens.groups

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.EmptyState
import com.roomsplits.app.ui.components.GroupTile
import com.roomsplits.app.ui.components.MemberStack
import com.roomsplits.app.ui.format.formatAmounts
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.amountTypography
import com.roomsplits.app.ui.theme.extendedColors
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.money.Money
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun GroupsScreen(
    onOpenGroup: (String) -> Unit,
    onCreateGroup: () -> Unit,
    onJoinGroup: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GroupsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is GroupsEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
        }
    }
    GroupsContent(state, viewModel::onIntent, onOpenGroup, onCreateGroup, snackbarHostState, modifier, onJoinGroup)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupsContent(
    state: GroupsState,
    onIntent: (GroupsIntent) -> Unit,
    onOpenGroup: (String) -> Unit,
    onCreateGroup: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    onJoinGroup: () -> Unit = {},
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Groups") },
                actions = {
                    IconButton(onClick = onJoinGroup) {
                        Icon(Icons.Outlined.GroupAdd, contentDescription = "Join a group")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (state.groups.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onCreateGroup,
                    icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    text = { Text("New group") },
                )
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = { onIntent(GroupsIntent.Refresh) },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }

                state.groups.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Outlined.Groups,
                        title = "No groups yet",
                        message = "Create a group for your flat, a trip, or anything you share. " +
                            "Then add people and expenses.",
                        action = "Create a group" to onCreateGroup,
                    )
                }

                else -> GroupList(state, onOpenGroup)
            }
        }
    }
}

@Composable
private fun GroupList(state: GroupsState, onOpenGroup: (String) -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
            // Bottom padding keeps the last card clear of the floating button.
            contentPadding = PaddingValues(
                start = MaterialTheme.spacing.screen,
                end = MaterialTheme.spacing.screen,
                top = MaterialTheme.spacing.sm,
                bottom = MaterialTheme.spacing.xxxl * 2,
            ),
            modifier = Modifier.widthIn(max = MaterialTheme.spacing.maxContentWidth).fillMaxSize(),
        ) {
            item(key = "summary") {
                BalanceSummaryCard(
                    state.owedToYou,
                    state.youOwe,
                    state.approxNet?.let {
                        Money(it, state.homeCurrency)
                    },
                )
            }
            items(state.groups, key = { it.id }) { group ->
                GroupCard(group, state.groupBalances[group.id].orEmpty(), onClick = { onOpenGroup(group.id) })
            }
        }
    }
}

/** "Overall, you are owed … / you owe …" across every group. */
@Composable
private fun BalanceSummaryCard(
    owedToYou: Map<String, Long>,
    youOwe: Map<String, Long>,
    approx: Money?,
    modifier: Modifier = Modifier,
) {
    AppCard(modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.padding(MaterialTheme.spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
            ) {
                if (owedToYou.isEmpty() && youOwe.isEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs)) {
                        Text("You're all settled up", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Nobody owes anybody anything right now.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    SummaryColumn("You are owed", owedToYou, MaterialTheme.extendedColors.positive, Modifier.weight(1f))
                    SummaryColumn("You owe", youOwe, MaterialTheme.extendedColors.negative, Modifier.weight(1f))
                }
            }
            approx?.let {
                ApproxLine(
                    it,
                    Modifier.padding(
                        start = MaterialTheme.spacing.lg,
                        end = MaterialTheme.spacing.lg,
                        bottom = MaterialTheme.spacing.md,
                    ),
                )
            }
        }
    }
}

@Composable
private fun SummaryColumn(label: String, amounts: Map<String, Long>, color: Color, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            if (amounts.isEmpty()) "Nothing" else formatAmounts(amounts),
            style = MaterialTheme.amountTypography.medium,
            color = if (amounts.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else color,
        )
    }
}

@Composable
private fun GroupCard(group: Group, balance: Map<String, Long>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    AppCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
            modifier = Modifier.padding(MaterialTheme.spacing.lg),
        ) {
            GroupTile(group.type)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs)) {
                Text(
                    group.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val people = if (group.members.size == 1) "Just you" else "${group.members.size} people"
                Text(
                    "$people · ${group.currency}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val owed = balance.filterValues { it > 0 }
                val owes = balance.filterValues { it < 0 }
                if (owed.isEmpty() && owes.isEmpty()) {
                    Text(
                        "settled up",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (owed.isNotEmpty()) {
                    Text(
                        "you are owed ${formatAmounts(owed)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.extendedColors.positive,
                    )
                }
                if (owes.isNotEmpty()) {
                    Text(
                        "you owe ${formatAmounts(owes)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.extendedColors.negative,
                    )
                }
            }
            MemberStack(group.members)
        }
    }
}
