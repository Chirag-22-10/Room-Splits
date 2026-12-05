package com.roomsplits.app.ui.screens.expenses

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
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.data.repository.SyncState
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.Avatar
import com.roomsplits.app.ui.components.CategoryTile
import com.roomsplits.app.ui.components.Pill
import com.roomsplits.app.ui.components.SectionHeader
import com.roomsplits.app.ui.format.monthName
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.amountTypography
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import com.roomsplits.shared.split.SplitMode
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun ExpenseDetailScreen(
    groupId: String,
    expenseId: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (Expense) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExpenseDetailViewModel = koinViewModel(key = "expense-$expenseId") { parametersOf(groupId, expenseId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is ExpenseDetailEffect.Deleted -> onDelete(effect.expense)
            is ExpenseDetailEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            ExpenseDetailEffect.Gone -> onBack()
        }
    }
    ExpenseDetailContent(state, viewModel::onIntent, onBack, onEdit, snackbarHostState, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseDetailContent(
    state: ExpenseDetailState,
    onIntent: (ExpenseDetailIntent) -> Unit,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Expense") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.expense != null) {
                        IconButton(onClick = onEdit, enabled = !state.deleting) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit expense")
                        }
                        IconButton(onClick = { onIntent(ExpenseDetailIntent.Delete) }, enabled = !state.deleting) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete expense")
                        }
                    }
                },
            )
        },
    ) { padding ->
        val local = state.expense
        val group = state.group
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            if (local == null || group == null) {
                CircularProgressIndicator(Modifier.padding(MaterialTheme.spacing.xxl))
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
                    modifier = Modifier
                        .widthIn(max = MaterialTheme.spacing.maxContentWidth)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = MaterialTheme.spacing.screen, vertical = MaterialTheme.spacing.lg),
                ) {
                    Header(local.expense, local.sync, state)
                    Breakdown(local.expense, group, state.myMemberId)
                    local.expense.notes?.let { Notes(it) }
                }
            }
        }
    }
}

@Composable
private fun Header(expense: Expense, sync: SyncState, state: ExpenseDetailState) {
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs)) {
        Text(
            expense.description,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics {
                heading()
            },
        )
        Text(
            MoneyFormat.display(Money(expense.amount, expense.currency)),
            style = MaterialTheme.amountTypography.large,
        )
        val date = "${expense.date.day} ${expense.date.monthName()} ${expense.date.year}"
        Text(
            state.addedBy?.let { "$date · added by $it" } ?: date,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val impact = impact(expense, state.myMemberId)
        impact.amount?.let {
            Text(
                "${impact.label.replaceFirstChar(Char::uppercase)} ${MoneyFormat.display(Money(it, expense.currency))}",
                style = MaterialTheme.typography.titleMedium,
                color = impact.color(),
            )
        }
        if (sync != SyncState.SYNCED) {
            Pill(
                if (sync == SyncState.SAVING) "Saving…" else "Not synced yet",
                container = MaterialTheme.colorScheme.tertiaryContainer,
                content = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}

@Composable
private fun Breakdown(expense: Expense, group: Group, myMemberId: String?) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = MaterialTheme.spacing.sm)) {
            SectionHeader(
                if (expense.payers.size == 1) "Paid by" else "Paid by ${expense.payers.size} people",
                Modifier.padding(horizontal = MaterialTheme.spacing.lg),
            )
            expense.payers.forEach { payer ->
                PersonRow(
                    group,
                    payer.memberId,
                    myMemberId,
                    detail = null,
                    amount = Money(payer.amount, expense.currency),
                )
            }
            HorizontalDivider(Modifier.padding(vertical = MaterialTheme.spacing.sm))
            SectionHeader(expense.splitMode.heading, Modifier.padding(horizontal = MaterialTheme.spacing.lg))
            expense.splits.forEach { split ->
                val detail = when (expense.splitMode) {
                    SplitMode.EQUAL, SplitMode.EXACT -> null
                    SplitMode.PERCENT -> MoneyFormat.editable(split.value, 2) + "%"
                    SplitMode.SHARES -> "${split.value} ${if (split.value == 1L) "share" else "shares"}"
                }
                PersonRow(group, split.memberId, myMemberId, detail, Money(split.amount, expense.currency))
            }
        }
    }
}

@Composable
private fun PersonRow(group: Group, memberId: String, myMemberId: String?, detail: String?, amount: Money) {
    val name = group.displayName(memberId, myMemberId)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.xs),
    ) {
        Avatar(group.members.firstOrNull { it.id == memberId }?.name ?: name)
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge)
            detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(MoneyFormat.display(amount), style = MaterialTheme.amountTypography.small)
    }
}

@Composable
private fun Notes(notes: String) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
            modifier = Modifier.padding(MaterialTheme.spacing.lg),
        ) {
            Icon(Icons.AutoMirrored.Outlined.Notes, contentDescription = "Notes")
            Text(notes, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

private val SplitMode.heading: String
    get() = when (this) {
        SplitMode.EQUAL -> "Split equally"
        SplitMode.EXACT -> "Split by exact amounts"
        SplitMode.PERCENT -> "Split by percentage"
        SplitMode.SHARES -> "Split by shares"
    }
