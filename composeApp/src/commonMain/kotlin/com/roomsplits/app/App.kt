package com.roomsplits.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.Avatar
import com.roomsplits.app.ui.components.PrimaryButton
import com.roomsplits.app.ui.components.SecondaryButton
import com.roomsplits.app.ui.components.SectionHeader
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.app.ui.theme.amountTypography
import com.roomsplits.app.ui.theme.extendedColors
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.AppInfo
import com.roomsplits.shared.platformName

@Composable
fun App() {
    RoomSplitsTheme {
        Scaffold { padding ->
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                Column(
                    modifier = Modifier
                        .widthIn(max = MaterialTheme.spacing.maxContentWidth)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(MaterialTheme.spacing.screen),
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                ) {
                    Spacer(Modifier.height(MaterialTheme.spacing.xl))
                    Text(AppInfo.NAME, style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "Split bills with roommates and friends. Running on ${platformName()}.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SectionHeader("Balances")
                    BalanceRow("Asha Mehta", "owes you", "₹1,250.00", positive = true)
                    BalanceRow("Rahul Verma", "you owe", "₹420.50", positive = false)
                    Spacer(Modifier.height(MaterialTheme.spacing.sm))
                    PrimaryButton("Add expense", onClick = {}, leadingIcon = Icons.Outlined.Add)
                    SecondaryButton("Settle up", onClick = {})
                }
            }
        }
    }
}

@Composable
private fun BalanceRow(name: String, label: String, amount: String, positive: Boolean) {
    val color = if (positive) MaterialTheme.extendedColors.positive else MaterialTheme.extendedColors.negative
    AppCard(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(MaterialTheme.spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        ) {
            Avatar(name)
            Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = color)
                Text(amount, style = MaterialTheme.amountTypography.medium, color = color)
            }
        }
    }
}
