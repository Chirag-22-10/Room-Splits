package com.roomsplits.app.ui.screens.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GroupOff
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.Avatar
import com.roomsplits.app.ui.components.EmptyState
import com.roomsplits.app.ui.components.GroupTile
import com.roomsplits.app.ui.components.Pill
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.MemberRole
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun GroupDetailScreen(
    groupId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onAddExpense: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GroupDetailViewModel = koinViewModel(key = "group-$groupId") { parametersOf(groupId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is GroupDetailEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
        }
    }
    GroupDetailContent(state, viewModel::onIntent, onBack, onEdit, onAddExpense, snackbarHostState, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupDetailContent(
    state: GroupDetailState,
    onIntent: (GroupDetailIntent) -> Unit,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onAddExpense: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val group = state.group
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(group?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (group != null) {
                        IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, contentDescription = "Edit group") }
                    }
                },
            )
        },
        floatingActionButton = {
            if (group != null) {
                ExtendedFloatingActionButton(
                    onClick = onAddExpense,
                    icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                    text = { Text("Add expense") },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
            when {
                group != null -> GroupBody(group, state, onIntent)

                state.unavailable -> EmptyState(
                    icon = Icons.Outlined.GroupOff,
                    title = "This group isn't available",
                    message = "It may have been deleted, or you're no longer a member.",
                    action = "Back to groups" to onBack,
                )

                state.loadError != null -> EmptyState(
                    icon = Icons.Outlined.CloudOff,
                    title = "Couldn't load this group",
                    message = state.loadError,
                    action = "Try again" to { onIntent(GroupDetailIntent.Refresh) },
                )

                else -> CircularProgressIndicator()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupBody(group: Group, state: GroupDetailState, onIntent: (GroupDetailIntent) -> Unit) {
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = { onIntent(GroupDetailIntent.Refresh) },
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = MaterialTheme.spacing.maxContentWidth)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                GroupHeader(group, Modifier.padding(horizontal = MaterialTheme.spacing.screen))
                PrimaryTabRow(
                    selectedTabIndex = state.tab.ordinal,
                    modifier = Modifier.padding(top = MaterialTheme.spacing.md),
                ) {
                    GroupTab.entries.forEach { tab ->
                        Tab(
                            selected = state.tab == tab,
                            onClick = { onIntent(GroupDetailIntent.SelectTab(tab)) },
                            text = { Text(tab.label) },
                        )
                    }
                }
                Box(
                    Modifier.fillMaxWidth().padding(MaterialTheme.spacing.screen),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    when (state.tab) {
                        GroupTab.Expenses -> EmptyState(
                            icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                            title = "No expenses yet",
                            message = "Add the first bill. Room Splits works out who owes whom.",
                        )

                        GroupTab.Balances -> EmptyState(
                            icon = Icons.Outlined.Handshake,
                            title = "All settled up",
                            message = "Balances appear here once expenses are added.",
                        )

                        GroupTab.Members -> MemberList(group.members, state.currentUserId)
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(group: Group, modifier: Modifier = Modifier) {
    AppCard(modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
            modifier = Modifier.padding(MaterialTheme.spacing.lg),
        ) {
            GroupTile(group.type, size = 56.dp)
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs)) {
                Text(group.name, style = MaterialTheme.typography.titleLarge)
                Text(
                    "${group.type.label} · ${group.members.size} ${if (group.members.size == 1) "person" else "people"} · ${group.currency}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MemberList(members: List<Member>, currentUserId: String?) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
        members.forEach { member ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                modifier = Modifier.fillMaxWidth().padding(vertical = MaterialTheme.spacing.xs),
            ) {
                Avatar(member.name)
                Column(Modifier.weight(1f)) {
                    val isMe = member.userId != null && member.userId == currentUserId
                    Text(
                        if (isMe) "${member.name} (you)" else member.name,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    member.email?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                when {
                    member.role == MemberRole.OWNER -> Pill("Owner")

                    member.isPlaceholder -> Pill(
                        "Not joined yet",
                        container = MaterialTheme.colorScheme.surfaceContainerHighest,
                        content = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
