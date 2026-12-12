package com.roomsplits.app.ui.screens.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GroupAdd
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.EmptyState
import com.roomsplits.app.ui.components.ErrorState
import com.roomsplits.app.ui.components.LoadingState
import com.roomsplits.app.ui.components.SectionHeader
import com.roomsplits.app.ui.format.friendly
import com.roomsplits.app.ui.format.today
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.model.Activity
import com.roomsplits.shared.model.ActivityType
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ActivityScreen(
    onOpenGroup: (String) -> Unit,
    onOpenExpense: (groupId: String, expenseId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ActivityViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is ActivityEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
        }
    }
    ActivityContent(
        state = state,
        onIntent = viewModel::onIntent,
        onOpen = { item ->
            val expenseId = item.entityId
            if (item.opensExpense &&
                expenseId != null
            ) {
                onOpenExpense(item.groupId, expenseId)
            } else {
                onOpenGroup(item.groupId)
            }
        },
        snackbarHostState = snackbarHostState,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityContent(
    state: ActivityState,
    onIntent: (ActivityIntent) -> Unit,
    onOpen: (Activity) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text("Activity") }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = { onIntent(ActivityIntent.Refresh) },
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when {
                state.loading -> LoadingState()

                state.items.isEmpty() && state.loadError != null -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    ErrorState(
                        message = if (state.loadError.offline) {
                            "Activity from your groups will appear here once you're connected."
                        } else {
                            state.loadError.message
                        },
                        offline = state.loadError.offline,
                        onRetry = { onIntent(ActivityIntent.Refresh) },
                    )
                }

                state.items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Outlined.Timeline,
                        title = "Nothing yet",
                        message = "Expenses, payments and changes in your groups will show up here.",
                    )
                }

                else -> Feed(state, onIntent, onOpen)
            }
        }
    }
}

@Composable
private fun Feed(state: ActivityState, onIntent: (ActivityIntent) -> Unit, onOpen: (Activity) -> Unit) {
    val zone = remember { TimeZone.currentSystemDefault() }
    val today = remember { today() }
    val days = remember(state.items) { state.items.groupBy { it.createdAt.toLocalDateTime(zone).date } }
    val currentOnIntent by rememberUpdatedState(onIntent)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
            contentPadding = PaddingValues(
                horizontal = MaterialTheme.spacing.screen,
                vertical = MaterialTheme.spacing.sm,
            ),
            modifier = Modifier.widthIn(max = MaterialTheme.spacing.maxContentWidth).fillMaxSize(),
        ) {
            days.forEach { (day, items) ->
                item(key = "day-$day") { SectionHeader(day.friendly(today)) }
                items(items, key = {
                    it.id
                }) { item -> ActivityRow(item, state.myUserId, zone, onClick = { onOpen(item) }) }
            }
            if (state.hasMore) {
                item(key = "more") {
                    // Reaching the end asks for the next page.
                    LaunchedEffect(state.items.size) { currentOnIntent(ActivityIntent.LoadMore) }
                    Box(
                        Modifier.fillMaxWidth().padding(MaterialTheme.spacing.lg),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityRow(item: Activity, myUserId: String?, zone: TimeZone, onClick: () -> Unit) {
    val sentence = item.sentence(myUserId)
    val time = item.createdAt.toLocalDateTime(zone).let {
        "${it.hour.toString().padStart(2, '0')}:${it.minute.toString().padStart(2, '0')}"
    }
    val amount = item.amountText()
    val meta = listOfNotNull(amount, time).joinToString(" · ")
    AppCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
            modifier = Modifier
                .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.md)
                .clearAndSetSemantics { contentDescription = "$sentence. $meta" },
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Icon(
                    item.type.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs)) {
                Text(sentence, style = MaterialTheme.typography.bodyLarge)
                Text(
                    meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val ActivityType.icon: ImageVector
    get() = when (this) {
        ActivityType.EXPENSE_ADDED -> Icons.AutoMirrored.Outlined.ReceiptLong
        ActivityType.EXPENSE_UPDATED, ActivityType.GROUP_UPDATED -> Icons.Outlined.Edit
        ActivityType.EXPENSE_DELETED, ActivityType.PAYMENT_DELETED -> Icons.Outlined.DeleteOutline
        ActivityType.EXPENSE_RESTORED -> Icons.Outlined.Restore
        ActivityType.PAYMENT_ADDED -> Icons.Outlined.Payments
        ActivityType.GROUP_CREATED -> Icons.Outlined.Groups
        ActivityType.MEMBER_ADDED -> Icons.Outlined.PersonAdd
        ActivityType.MEMBER_REMOVED -> Icons.Outlined.PersonRemove
        ActivityType.MEMBER_JOINED -> Icons.Outlined.GroupAdd
        ActivityType.MEMBER_LEFT -> Icons.AutoMirrored.Outlined.ExitToApp
    }
