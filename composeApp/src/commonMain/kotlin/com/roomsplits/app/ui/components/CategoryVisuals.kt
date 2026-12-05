package com.roomsplits.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.House
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.LocalMovies
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.ShoppingBasket
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.roomsplits.shared.model.ExpenseCategory

val ExpenseCategory.icon: ImageVector
    get() = when (this) {
        ExpenseCategory.GENERAL -> Icons.AutoMirrored.Outlined.ReceiptLong
        ExpenseCategory.GROCERIES -> Icons.Outlined.ShoppingBasket
        ExpenseCategory.DINING -> Icons.Outlined.Restaurant
        ExpenseCategory.RENT -> Icons.Outlined.House
        ExpenseCategory.UTILITIES -> Icons.Outlined.Bolt
        ExpenseCategory.HOUSEHOLD -> Icons.Outlined.CleaningServices
        ExpenseCategory.TRANSPORT -> Icons.Outlined.DirectionsCar
        ExpenseCategory.TRAVEL -> Icons.Outlined.Flight
        ExpenseCategory.ENTERTAINMENT -> Icons.Outlined.LocalMovies
        ExpenseCategory.SHOPPING -> Icons.Outlined.ShoppingBag
        ExpenseCategory.HEALTH -> Icons.Outlined.LocalHospital
    }

/** Container and content colours per category, from the theme so both light and dark stay readable. */
@Composable
private fun ExpenseCategory.colors(): Pair<Color, Color> {
    val c = MaterialTheme.colorScheme
    return when (this) {
        ExpenseCategory.GROCERIES, ExpenseCategory.HOUSEHOLD, ExpenseCategory.HEALTH ->
            c.primaryContainer to c.onPrimaryContainer

        ExpenseCategory.DINING, ExpenseCategory.ENTERTAINMENT, ExpenseCategory.SHOPPING ->
            c.tertiaryContainer to c.onTertiaryContainer

        ExpenseCategory.RENT, ExpenseCategory.UTILITIES -> c.secondaryContainer to c.onSecondaryContainer

        ExpenseCategory.TRANSPORT, ExpenseCategory.TRAVEL -> c.errorContainer to c.onErrorContainer

        ExpenseCategory.GENERAL -> c.surfaceContainerHighest to c.onSurfaceVariant
    }
}

/** Rounded tile with the category's icon. Decorative: callers describe the category in text. */
@Composable
fun CategoryTile(category: ExpenseCategory, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val (container, content) = category.colors()
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size).clip(MaterialTheme.shapes.medium).background(container),
    ) {
        Icon(category.icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.55f))
    }
}
