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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.GroupOff
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.platform.ExportFile
import com.roomsplits.app.platform.rememberFileExporter
import com.roomsplits.app.platform.rememberShareText
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.AppTextField
import com.roomsplits.app.ui.components.Avatar
import com.roomsplits.app.ui.components.EmptyState
import com.roomsplits.app.ui.components.ErrorBanner
import com.roomsplits.app.ui.components.ErrorState
import com.roomsplits.app.ui.components.GroupTile
import com.roomsplits.app.ui.components.LoadingState
import com.roomsplits.app.ui.components.Pill
import com.roomsplits.app.ui.components.SecondaryButton
import com.roomsplits.app.ui.format.monthName
import com.roomsplits.app.ui.format.today
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.screens.expenses.ExpenseFilterSheet
import com.roomsplits.app.ui.screens.expenses.ExpenseList
import com.roomsplits.app.ui.screens.expenses.ExpenseSearchBar
import com.roomsplits.app.ui.screens.expenses.filtered
import com.roomsplits.app.ui.screens.expenses.filteredPayments
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.balance.Debt
import com.roomsplits.shared.export.GroupCsv
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.MemberRole
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import com.roomsplits.shared.validation.InviteCodes
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun GroupDetailScreen(
    groupId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onAddExpense: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    onConsumeMessage: () -> Unit = {},
    deletedExpense: Expense? = null,
    onConsumeDeletedExpense: () -> Unit = {},
    onOpenExpense: (String) -> Unit = {},
    onSettle: (Debt?) -> Unit = {},
    onAddPeople: () -> Unit = {},
    viewModel: GroupDetailViewModel = koinViewModel(key = "group-$groupId") { parametersOf(groupId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val exportScope = rememberCoroutineScope()
    val exportPdf = rememberFileExporter { saved ->
        if (saved) exportScope.launch { snackbarHostState.showSnackbar("Summary exported") }
    }
    val currentOnConsumeMessage by rememberUpdatedState(onConsumeMessage)
    val currentOnConsumeDeletedExpense by rememberUpdatedState(onConsumeDeletedExpense)
    LaunchedEffect(deletedExpense) {
        val expense = deletedExpense ?: return@LaunchedEffect
        currentOnConsumeDeletedExpense()
        val result = snackbarHostState.showSnackbar(
            message = "Deleted \"${expense.description}\"",
            actionLabel = "Undo",
            duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.onIntent(GroupDetailIntent.RestoreExpense(expense))
    }
    LaunchedEffect(message) {
        if (message != null) {
            currentOnConsumeMessage()
            snackbarHostState.showSnackbar(message)
        }
    }
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is GroupDetailEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            GroupDetailEffect.Closed -> onBack()
            is GroupDetailEffect.ExportFile -> exportPdf(ExportFile(effect.name, effect.mimeType, effect.bytes))
        }
    }
    GroupDetailContent(
        state,
        viewModel::onIntent,
        onBack,
        onEdit,
        onAddExpense,
        snackbarHostState,
        modifier,
        onOpenExpense = onOpenExpense,
        onSettle = onSettle,
        onAddPeople = onAddPeople,
    )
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
    onOpenExpense: (String) -> Unit = {},
    onSettle: (Debt?) -> Unit = {},
    onAddPeople: () -> Unit = {},
) {
    val group = state.group
    val scope = rememberCoroutineScope()
    val exportFile = rememberFileExporter { saved ->
        if (saved) scope.launch { snackbarHostState.showSnackbar("Expenses exported") }
    }
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(group?.titleFor(state.currentUserId).orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (group != null) {
                        IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, contentDescription = "Edit group") }
                        GroupMenu(
                            isOwner = state.isOwner,
                            onAction = { onIntent(GroupDetailIntent.AskGroupAction(it)) },
                            onExportPdf = { onIntent(GroupDetailIntent.ExportPdf) },
                            onExport = {
                                exportFile(
                                    ExportFile(
                                        GroupCsv.fileName(group),
                                        GroupCsv.MIME_TYPE,
                                        GroupCsv.build(
                                            group,
                                            state.expenses.map {
                                                it.expense
                                            },
                                            state.settlements,
                                        ).encodeToByteArray(),
                                    ),
                                )
                            },
                        )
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
                group != null -> GroupBody(group, state, onIntent, onOpenExpense, onSettle, onAddPeople)

                state.unavailable -> EmptyState(
                    icon = Icons.Outlined.GroupOff,
                    title = "This group isn't available",
                    message = "It may have been deleted, or you're no longer a member.",
                    action = "Back to groups" to onBack,
                )

                state.loadError != null -> ErrorState(
                    message = state.loadError,
                    title = "Couldn't load this group",
                    onRetry = { onIntent(GroupDetailIntent.Refresh) },
                )

                else -> LoadingState()
            }
        }
    }
    state.confirmGroupAction?.let { action ->
        val name = group?.name.orEmpty()
        AlertDialog(
            onDismissRequest = { onIntent(GroupDetailIntent.DismissGroupAction) },
            title = { Text(if (action == GroupAction.Leave) "Leave $name?" else "Delete $name?") },
            text = {
                Text(
                    if (action == GroupAction.Leave) {
                        "You'll stop seeing this group and its expenses. Someone can invite you back later."
                    } else {
                        "This removes the group and all its expenses for everyone. This can't be undone."
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { onIntent(GroupDetailIntent.ConfirmGroupAction) },
                    enabled = !state.groupActionInProgress,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(if (action == GroupAction.Leave) "Leave" else "Delete") }
            },
            dismissButton = {
                TextButton(onClick = {
                    onIntent(GroupDetailIntent.DismissGroupAction)
                }, enabled = !state.groupActionInProgress) {
                    Text("Cancel")
                }
            },
        )
    }
    state.invite?.let { dialog ->
        val share = rememberShareText()
        val scope = rememberCoroutineScope()
        InviteDialog(
            dialog = dialog,
            groupName = group?.name.orEmpty(),
            onShare = { text ->
                if (!share(text)) scope.launch { snackbarHostState.showSnackbar("Invite link copied") }
            },
            onDismiss = { onIntent(GroupDetailIntent.DismissInvite) },
        )
    }
    state.confirmDeleteSettlement?.let { payment ->
        val from = group?.members?.firstOrNull { it.id == payment.fromMemberId }?.name ?: "Someone"
        val to = group?.members?.firstOrNull { it.id == payment.toMemberId }?.name ?: "someone"
        AlertDialog(
            onDismissRequest = { onIntent(GroupDetailIntent.DismissDeleteSettlement) },
            title = { Text("Delete this payment?") },
            text = {
                Text(
                    "$from paid $to ${MoneyFormat.display(Money(payment.amount, payment.currency))} on " +
                        "${payment.date.day} ${payment.date.monthName()}. Deleting it puts the debt back on the balances.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { onIntent(GroupDetailIntent.ConfirmDeleteSettlement) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { onIntent(GroupDetailIntent.DismissDeleteSettlement) }) { Text("Cancel") }
            },
        )
    }
    state.confirmRemove?.let { member ->
        AlertDialog(
            onDismissRequest = { onIntent(GroupDetailIntent.DismissRemoveMember) },
            title = { Text("Remove ${member.name}?") },
            text = { Text("They'll no longer see this group. Expenses they were part of stay as they are.") },
            confirmButton = {
                TextButton(
                    onClick = { onIntent(GroupDetailIntent.ConfirmRemoveMember) },
                    enabled = !state.removing,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { onIntent(GroupDetailIntent.DismissRemoveMember) }, enabled = !state.removing) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupBody(
    group: Group,
    state: GroupDetailState,
    onIntent: (GroupDetailIntent) -> Unit,
    onOpenExpense: (String) -> Unit,
    onSettle: (Debt?) -> Unit,
    onAddPeople: () -> Unit,
) {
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
                GroupHeader(group, state.currentUserId, Modifier.padding(horizontal = MaterialTheme.spacing.screen))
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
                        GroupTab.Expenses -> if (state.expenses.isEmpty() && state.settlements.isEmpty()) {
                            EmptyState(
                                icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                                title = "No expenses yet",
                                message = "Add the first bill. Room Splits works out who owes whom.",
                            )
                        } else {
                            ExpensesTab(group, state, onIntent, onOpenExpense)
                        }

                        GroupTab.Balances -> BalancesTab(
                            group,
                            state.balances,
                            state.myMemberId,
                            onSettle,
                            Modifier.padding(bottom = 72.dp),
                            approxTotal = state.approxTotal,
                        )

                        GroupTab.Members -> MemberList(
                            group.members,
                            state.currentUserId,
                            onIntent,
                            onAddPeople,
                            canAddPeople = !group.isDirect,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(group: Group, currentUserId: String?, modifier: Modifier = Modifier) {
    AppCard(modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
            modifier = Modifier.padding(MaterialTheme.spacing.lg),
        ) {
            GroupTile(group.type, size = 56.dp)
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs)) {
                Text(group.titleFor(currentUserId), style = MaterialTheme.typography.titleLarge)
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
private fun MemberList(
    members: List<Member>,
    currentUserId: String?,
    onIntent: (GroupDetailIntent) -> Unit,
    onAddPeople: () -> Unit,
    canAddPeople: Boolean = true,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
        Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
            // A 1:1 group is always just the two of you; the invite link still brings in a friend without an account.
            if (canAddPeople) {
                SecondaryButton(
                    text = "Add people",
                    onClick = onAddPeople,
                    leadingIcon = Icons.Outlined.PersonAdd,
                    modifier = Modifier.weight(1f),
                )
            }
            SecondaryButton(
                text = "Invite link",
                onClick = { onIntent(GroupDetailIntent.OpenInvite) },
                leadingIcon = Icons.Outlined.Link,
                modifier = Modifier.weight(1f),
            )
        }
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
                if (member.role != MemberRole.OWNER) {
                    IconButton(onClick = { onIntent(GroupDetailIntent.AskRemoveMember(member)) }) {
                        Icon(Icons.Outlined.PersonRemove, contentDescription = "Remove ${member.name}")
                    }
                }
            }
        }
    }
}

@Composable
private fun InviteDialog(dialog: InviteDialog, groupName: String, onShare: (String) -> Unit, onDismiss: () -> Unit) {
    val invite = dialog.invite
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Invite people") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
                when {
                    invite != null -> {
                        Text(
                            "Anyone with this link or code can join \"$groupName\" after signing in.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            InviteCodes.format(invite.code),
                            style = MaterialTheme.typography.headlineMedium,
                            letterSpacing = 4.sp,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        )
                        Text(
                            invite.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    dialog.error != null -> ErrorBanner(dialog.error)

                    else -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    invite?.let {
                        onShare("Join \"$groupName\" on Room Splits: ${it.url} (code ${InviteCodes.format(it.code)})")
                    }
                },
                enabled = invite != null,
            ) { Text("Share invite") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
private fun GroupMenu(
    isOwner: Boolean,
    onAction: (GroupAction) -> Unit,
    onExport: () -> Unit,
    onExportPdf: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "More options") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Export to CSV") },
                leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                onClick = {
                    open = false
                    onExport()
                },
            )
            DropdownMenuItem(
                text = { Text("Summary as PDF") },
                leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                onClick = {
                    open = false
                    onExportPdf()
                },
            )
            DropdownMenuItem(
                text = { Text("Leave group") },
                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.ExitToApp, contentDescription = null) },
                onClick = {
                    open = false
                    onAction(GroupAction.Leave)
                },
            )
            if (isOwner) {
                DropdownMenuItem(
                    text = { Text("Delete group", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = {
                        Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    },
                    onClick = {
                        open = false
                        onAction(GroupAction.Delete)
                    },
                )
            }
        }
    }
}

@Composable
private fun ExpensesTab(
    group: Group,
    state: GroupDetailState,
    onIntent: (GroupDetailIntent) -> Unit,
    onOpenExpense: (String) -> Unit,
) {
    val today = remember { today() }
    val filters = state.filters
    val expenses = remember(state.expenses, filters, group) { state.expenses.filtered(filters, group, today) }
    val payments =
        remember(state.settlements, filters, group) { state.settlements.filteredPayments(filters, group, today) }
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
        ExpenseSearchBar(
            filters = filters,
            group = group,
            myMemberId = state.myMemberId,
            onQueryChange = { onIntent(GroupDetailIntent.SearchChanged(it)) },
            onOpenFilters = { onIntent(GroupDetailIntent.FilterSheetShown(true)) },
            onRemoveCategory = { onIntent(GroupDetailIntent.CategoryFilterToggled(it)) },
            onClearMember = { onIntent(GroupDetailIntent.MemberFilterChanged(null)) },
            onClearDate = { onIntent(GroupDetailIntent.DateFilterChanged(null)) },
        )
        if (expenses.isEmpty() && payments.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.SearchOff,
                title = "No matches",
                message = "Nothing matches your search and filters.",
                action = "Clear search and filters" to { onIntent(GroupDetailIntent.ClearFilters) },
            )
        } else {
            // Bottom padding keeps the last row clear of the floating button.
            ExpenseList(
                expenses,
                group,
                state.myMemberId,
                Modifier.padding(bottom = 72.dp),
                settlements = payments,
                onOpen = { onOpenExpense(it.expense.id) },
                onOpenSettlement = { onIntent(GroupDetailIntent.AskDeleteSettlement(it)) },
            )
        }
    }
    if (state.showFilters) {
        ExpenseFilterSheet(
            filters = filters,
            group = group,
            myMemberId = state.myMemberId,
            onToggleCategory = { onIntent(GroupDetailIntent.CategoryFilterToggled(it)) },
            onMemberChange = { onIntent(GroupDetailIntent.MemberFilterChanged(it)) },
            onDateChange = { onIntent(GroupDetailIntent.DateFilterChanged(it)) },
            onClear = { onIntent(GroupDetailIntent.ClearFilters) },
            onDismiss = { onIntent(GroupDetailIntent.FilterSheetShown(false)) },
        )
    }
}
