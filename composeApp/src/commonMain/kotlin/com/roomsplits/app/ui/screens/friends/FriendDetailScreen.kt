package com.roomsplits.app.ui.screens.friends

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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.Avatar
import com.roomsplits.app.ui.components.EmptyState
import com.roomsplits.app.ui.components.GroupTile
import com.roomsplits.app.ui.components.LoadingState
import com.roomsplits.app.ui.components.PrimaryButton
import com.roomsplits.app.ui.components.SectionHeader
import com.roomsplits.app.ui.format.formatAmounts
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.amountTypography
import com.roomsplits.app.ui.theme.extendedColors
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.balance.Debt
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun FriendDetailScreen(
    friendKey: String,
    onBack: () -> Unit,
    onOpenGroup: (String) -> Unit,
    onAddExpense: (groupId: String) -> Unit,
    onSettle: (groupId: String, Debt) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FriendDetailViewModel = koinViewModel(key = "friend-$friendKey") { parametersOf(friendKey) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is FriendDetailEffect.OpenExpenseEditor -> onAddExpense(effect.groupId)
            is FriendDetailEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
        }
    }
    FriendDetailContent(state, viewModel::onIntent, onBack, onOpenGroup, onSettle, snackbarHostState, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendDetailContent(
    state: FriendDetailState,
    onIntent: (FriendDetailIntent) -> Unit,
    onBack: () -> Unit,
    onOpenGroup: (String) -> Unit,
    onSettle: (groupId: String, Debt) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(state.friend?.name.orEmpty()) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        val friend = state.friend
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            if (friend == null) {
                if (state.loaded) {
                    EmptyState(
                        icon = Icons.Outlined.PersonOff,
                        title = "Not in your friends",
                        message = "You no longer share a group with this person.",
                        action = "Back" to onBack,
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else {
                    LoadingState()
                }
                return@Box
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
                modifier = Modifier
                    .widthIn(max = MaterialTheme.spacing.maxContentWidth)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MaterialTheme.spacing.screen, vertical = MaterialTheme.spacing.lg),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
                ) {
                    Avatar(friend.name, size = 64.dp)
                    Column {
                        Text(friend.name, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            friend.email ?: "Not on Room Splits yet",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val owedToYou = friend.amounts.filterValues { it > 0 }
                val youOwe = friend.amounts.filterValues { it < 0 }
                if (owedToYou.isEmpty() && youOwe.isEmpty()) {
                    Text(
                        "You and ${friend.name} are settled up",
                        style = MaterialTheme.amountTypography.medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (owedToYou.isNotEmpty()) {
                    Text(
                        "${friend.name} owes you ${formatAmounts(owedToYou)}",
                        style = MaterialTheme.amountTypography.medium,
                        color = MaterialTheme.extendedColors.positive,
                    )
                }
                if (youOwe.isNotEmpty()) {
                    Text(
                        "You owe ${friend.name} ${formatAmounts(youOwe)}",
                        style = MaterialTheme.amountTypography.medium,
                        color = MaterialTheme.extendedColors.negative,
                    )
                }
                PrimaryButton(
                    text = "Add expense with ${friend.name}",
                    onClick = { onIntent(FriendDetailIntent.AddExpense) },
                    leadingIcon = Icons.Outlined.Add,
                    loading = state.opening,
                )
                if (state.shared.isNotEmpty()) {
                    SectionHeader("Where you share costs")
                    state.shared.forEach { shared ->
                        AppCard(Modifier.fillMaxWidth(), onClick = { onOpenGroup(shared.group.id) }) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                                modifier = Modifier.padding(
                                    start = MaterialTheme.spacing.lg,
                                    top = MaterialTheme.spacing.md,
                                    bottom = MaterialTheme.spacing.md,
                                    end = MaterialTheme.spacing.xs,
                                ),
                            ) {
                                GroupTile(shared.group.type, size = 40.dp)
                                Text(
                                    if (shared.group.isDirect) "Just the two of you" else shared.group.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                BalanceLabel(shared.amounts)
                                shared.settle.firstOrNull()?.let { debt ->
                                    TextButton(onClick = { onSettle(shared.group.id, debt) }) { Text("Settle") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
