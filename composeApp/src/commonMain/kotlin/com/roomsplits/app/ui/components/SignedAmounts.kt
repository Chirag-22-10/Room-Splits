package com.roomsplits.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.roomsplits.app.ui.format.formatAmounts
import com.roomsplits.app.ui.theme.amountTypography
import com.roomsplits.app.ui.theme.extendedColors

/**
 * A balance per currency, from one person's side (positive = owed to them). Each direction gets its own line,
 * because with several currencies someone can be owed rupees and owe baht at the same time.
 */
@Composable
fun SignedAmounts(
    nets: Map<String, Long>,
    owedLabel: String,
    owesLabel: String,
    settledLabel: String,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.End,
    amountStyle: TextStyle = MaterialTheme.amountTypography.small,
    labelStyle: TextStyle = MaterialTheme.typography.labelSmall,
    owedColor: Color = MaterialTheme.extendedColors.positive,
    owesColor: Color = MaterialTheme.extendedColors.negative,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val owed = nets.filterValues { it > 0 }
    val owes = nets.filterValues { it < 0 }
    Column(modifier, horizontalAlignment = horizontalAlignment) {
        if (owed.isEmpty() && owes.isEmpty()) {
            Text(settledLabel, style = labelStyle, color = labelColor)
        }
        if (owed.isNotEmpty()) {
            Text(owedLabel, style = labelStyle, color = labelColor)
            Text(formatAmounts(owed), style = amountStyle, color = owedColor)
        }
        if (owes.isNotEmpty()) {
            Text(owesLabel, style = labelStyle, color = labelColor)
            Text(formatAmounts(owes), style = amountStyle, color = owesColor)
        }
    }
}
