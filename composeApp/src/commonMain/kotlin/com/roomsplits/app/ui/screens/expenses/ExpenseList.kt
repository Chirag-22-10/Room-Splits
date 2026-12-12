package com.roomsplits.app.ui.screens.expenses

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.roomsplits.app.data.repository.LocalExpense
import com.roomsplits.app.data.repository.SyncState
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.CategoryTile
import com.roomsplits.app.ui.components.SectionHeader
import com.roomsplits.app.ui.format.monthYear
import com.roomsplits.app.ui.format.shortMonth
import com.roomsplits.app.ui.theme.amountTypography
import com.roomsplits.app.ui.theme.extendedColors
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.Settlement
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import kotlinx.datetime.LocalDate
import kotlin.time.Instant

/** A group's expenses and payments, newest first, under month headings. */
@Composable
fun ExpenseList(
    expenses: List<LocalExpense>,
    group: Group,
    myMemberId: String?,
    modifier: Modifier = Modifier,
    settlements: List<Settlement> = emptyList(),
    onOpen: ((LocalExpense) -> Unit)? = null,
    onOpenSettlement: ((Settlement) -> Unit)? = null,
) {
    val entries = expenses.map { ListEntry.Bill(it) } + settlements.map { ListEntry.Paid(it) }
    val sorted = entries.sortedWith(compareByDescending<ListEntry> { it.date }.thenByDescending { it.updatedAt })
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
        sorted.groupBy { it.date.monthYear() }.forEach { (month, items) ->
            SectionHeader(month, Modifier.padding(top = MaterialTheme.spacing.sm))
            items.forEach { entry ->
                when (entry) {
                    is ListEntry.Bill -> ExpenseRow(
                        entry.local,
                        group,
                        myMemberId,
                        onClick = onOpen?.let {
                            { it(entry.local) }
                        },
                    )

                    is ListEntry.Paid -> PaymentRow(
                        entry.settlement,
                        group,
                        myMemberId,
                        onClick = onOpenSettlement?.let { { it(entry.settlement) } },
                    )
                }
            }
        }
    }
}

private sealed interface ListEntry {
    val date: LocalDate
    val updatedAt: Instant

    data class Bill(val local: LocalExpense) : ListEntry {
        override val date get() = local.expense.date
        override val updatedAt get() = local.expense.updatedAt
    }

    data class Paid(val settlement: Settlement) : ListEntry {
        override val date get() = settlement.date
        override val updatedAt get() = settlement.updatedAt
    }
}

/** "Rahul paid you ₹500.00": a payment, drawn quieter than an expense. */
@Composable
private fun PaymentRow(settlement: Settlement, group: Group, myMemberId: String?, onClick: (() -> Unit)?) {
    val from = group.displayName(settlement.fromMemberId, myMemberId)
    val to = if (settlement.toMemberId == myMemberId) "you" else group.displayName(settlement.toMemberId, myMemberId)
    val amount = MoneyFormat.display(Money(settlement.amount, settlement.currency))
    val details = listOfNotNull(settlement.method, settlement.note).joinToString(" · ")
    AppCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
            modifier = Modifier
                .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.md)
                .clearAndSetSemantics {
                    contentDescription =
                        listOf("Payment", "$from paid $to $amount", details).filter {
                            it.isNotEmpty()
                        }.joinToString(", ")
                },
        ) {
            Column(Modifier.width(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    settlement.date.shortMonth(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(settlement.date.day.toString(), style = MaterialTheme.typography.titleMedium)
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.extendedColors.positiveContainer),
            ) {
                Icon(
                    Icons.Outlined.Payments,
                    contentDescription = null,
                    tint = MaterialTheme.extendedColors.onPositiveContainer,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs)) {
                Text(
                    "$from paid $to",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (details.isNotEmpty()) {
                    Text(
                        details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                amount,
                style = MaterialTheme.amountTypography.small,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ExpenseRow(local: LocalExpense, group: Group, myMemberId: String?, onClick: (() -> Unit)?) {
    val expense = local.expense
    val paidSummary = paidSummary(expense, group, myMemberId)
    val impact = impact(expense, myMemberId)
    AppCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
            modifier = Modifier
                .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.md)
                .clearAndSetSemantics {
                    contentDescription = listOfNotNull(
                        expense.description,
                        expense.category.label,
                        MoneyFormat.display(Money(expense.amount, expense.currency)),
                        paidSummary,
                        impact.label +
                            (impact.amount?.let { " " + MoneyFormat.display(Money(it, expense.currency)) } ?: ""),
                        syncLabel(local.sync),
                    ).joinToString(", ")
                },
        ) {
            Column(Modifier.width(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    expense.date.shortMonth(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(expense.date.day.toString(), style = MaterialTheme.typography.titleMedium)
            }
            CategoryTile(expense.category)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs)) {
                Text(
                    expense.description,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    paidSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                syncLabel(local.sync)?.let { label ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs),
                    ) {
                        Icon(
                            if (local.sync == SyncState.SAVING) Icons.Outlined.CloudUpload else Icons.Outlined.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    impact.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = impact.color(),
                    textAlign = TextAlign.End,
                )
                impact.amount?.let {
                    Text(
                        MoneyFormat.display(Money(it, expense.currency)),
                        style = MaterialTheme.amountTypography.small,
                        color = impact.color(),
                    )
                }
            }
        }
    }
}

private fun syncLabel(sync: SyncState): String? = when (sync) {
    SyncState.SYNCED -> null
    SyncState.SAVING -> "Saving…"
    SyncState.LOCAL_ONLY -> "Not synced yet"
}

/** "You paid ₹1,200.00", "Rahul paid ₹1,200.00" or "2 people paid ₹1,200.00". */
internal fun paidSummary(expense: Expense, group: Group, myMemberId: String?): String {
    val total = MoneyFormat.display(Money(expense.amount, expense.currency))
    val payers = expense.payers.filter { it.amount > 0 }
    return when (payers.size) {
        1 -> "${group.displayName(payers.single().memberId, myMemberId)} paid $total"
        else -> "${payers.size} people paid $total"
    }
}

internal enum class ImpactKind { Lent, Borrowed, NotInvolved }

internal data class Impact(val kind: ImpactKind, val amount: Long?) {
    val label: String
        get() = when (kind) {
            ImpactKind.Lent -> "you lent"
            ImpactKind.Borrowed -> "you borrowed"
            ImpactKind.NotInvolved -> "not involved"
        }

    @Composable
    fun color(): Color = when (kind) {
        ImpactKind.Lent -> MaterialTheme.extendedColors.positive
        ImpactKind.Borrowed -> MaterialTheme.extendedColors.negative
        ImpactKind.NotInvolved -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}

/** What this expense means for the signed-in user. */
internal fun impact(expense: Expense, myMemberId: String?): Impact {
    if (myMemberId == null || !expense.involves(myMemberId)) return Impact(ImpactKind.NotInvolved, null)
    val net = expense.netFor(myMemberId)
    return when {
        net < 0 -> Impact(ImpactKind.Lent, -net)
        net > 0 -> Impact(ImpactKind.Borrowed, net)
        else -> Impact(ImpactKind.NotInvolved, null)
    }
}
