package com.roomsplits.app.ui.screens.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.Avatar
import com.roomsplits.app.ui.components.EmptyState
import com.roomsplits.app.ui.components.SecondaryButton
import com.roomsplits.app.ui.components.SectionHeader
import com.roomsplits.app.ui.format.Standing
import com.roomsplits.app.ui.format.formatAmounts
import com.roomsplits.app.ui.format.standingOf
import com.roomsplits.app.ui.screens.expenses.displayName
import com.roomsplits.app.ui.theme.amountTypography
import com.roomsplits.app.ui.theme.extendedColors
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.balance.Debt
import com.roomsplits.shared.balance.GroupBalances
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat

/** Who stands where in a group, and the payments that would settle it. */
@Composable
fun BalancesTab(
    group: Group,
    balances: GroupBalances,
    myMemberId: String?,
    onSettle: (Debt?) -> Unit,
    modifier: Modifier = Modifier,
    approxTotal: Long? = null,
) {
    if (balances.isSettled) {
        EmptyState(
            icon = Icons.Outlined.Handshake,
            title = "All settled up",
            message = "Nobody in ${group.name} owes anything. New expenses will show up here.",
            modifier = modifier,
        )
        return
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
        myMemberId?.let {
            MyPosition(
                balances.netsFor(it),
                approxTotal?.let { total ->
                    Money(total, group.currency)
                },
                onSettleUp = { onSettle(null) },
            )
        }

        SectionHeader("Suggested payments")
        Text(
            if (group.simplifyDebts) {
                "Simplified to as few payments as possible. You can turn this off in group settings."
            } else {
                "Who owes whom, expense by expense. Turn on simplifying in group settings for fewer payments."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = MaterialTheme.spacing.xs)) {
                // Payments that involve you first.
                balances.debts.sortedByDescending { it.from == myMemberId || it.to == myMemberId }.forEach { debt ->
                    DebtRow(group, debt, myMemberId, onSettle = { onSettle(debt) })
                }
            }
        }

        SectionHeader("Everyone's balance")
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = MaterialTheme.spacing.xs)) {
                group.members.forEach { member ->
                    MemberBalanceRow(group, member.id, balances.netsFor(member.id), myMemberId)
                }
            }
        }
    }
}

@Composable
private fun MyPosition(nets: Map<String, Long>, approx: Money?, onSettleUp: () -> Unit) {
    val standing = standingOf(nets)
    val color = standing.color()
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(MaterialTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs),
        ) {
            Text(
                when (standing) {
                    Standing.Owed -> "You are owed"
                    Standing.Owes -> "You owe"
                    Standing.Settled -> "You're settled up"
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (standing != Standing.Settled) {
                Text(formatAmounts(nets), style = MaterialTheme.amountTypography.large, color = color)
                approx?.let { ApproxLine(it) }
                SecondaryButton(
                    "Settle up",
                    onClick = onSettleUp,
                    leadingIcon = Icons.Outlined.Payments,
                    modifier = Modifier.padding(top = MaterialTheme.spacing.sm),
                )
            }
        }
    }
}

/** Green when owed, red when owing, neutral when square. */
@Composable
private fun Standing.color(): Color = when (this) {
    Standing.Owed -> MaterialTheme.extendedColors.positive
    Standing.Owes -> MaterialTheme.extendedColors.negative
    Standing.Settled -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun DebtRow(group: Group, debt: Debt, myMemberId: String?, onSettle: () -> Unit) {
    val from = group.displayName(debt.from, myMemberId)
    val to = group.displayName(debt.to, myMemberId)
    val amount = MoneyFormat.display(Money(debt.amount, debt.currency))
    // "You pay Asha", "Rahul pays you", "Rahul pays Asha"
    val sentence = "$from ${if (debt.from == myMemberId) "pay" else "pays"} ${if (debt.to == myMemberId) "you" else to}"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
        modifier = Modifier.fillMaxWidth().padding(start = MaterialTheme.spacing.lg, end = MaterialTheme.spacing.xs),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs),
            modifier = Modifier.clearAndSetSemantics { contentDescription = "$sentence $amount" },
        ) {
            Avatar(group.members.firstOrNull { it.id == debt.from }?.name ?: from, size = 32.dp)
            Icon(
                Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Avatar(group.members.firstOrNull { it.id == debt.to }?.name ?: to, size = 32.dp)
        }
        Column(Modifier.weight(1f).padding(start = MaterialTheme.spacing.xs)) {
            Text(sentence, style = MaterialTheme.typography.bodyLarge)
            Text(
                amount,
                style = MaterialTheme.amountTypography.small,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onSettle) { Text("Settle") }
    }
}

@Composable
private fun MemberBalanceRow(group: Group, memberId: String, nets: Map<String, Long>, myMemberId: String?) {
    val name = group.displayName(memberId, myMemberId)
    val standing = standingOf(nets)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.sm),
    ) {
        Avatar(group.members.firstOrNull { it.id == memberId }?.name ?: name)
        Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                when (standing) {
                    Standing.Owed -> "gets back"
                    Standing.Owes -> "owes"
                    Standing.Settled -> "settled up"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (standing != Standing.Settled) {
                Text(
                    formatAmounts(nets),
                    style = MaterialTheme.amountTypography.small,
                    color = standing.color(),
                )
            }
        }
    }
}

/** "≈ ₹1,240.00 in total at today's rates": only shown when balances span several currencies. */
@Composable
fun ApproxLine(total: Money, modifier: Modifier = Modifier) {
    val sign = if (total.minor < 0) "−" else ""
    Text(
        "≈ $sign${MoneyFormat.display(Money(kotlin.math.abs(total.minor), total.currency))} in total at today's rates",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}
