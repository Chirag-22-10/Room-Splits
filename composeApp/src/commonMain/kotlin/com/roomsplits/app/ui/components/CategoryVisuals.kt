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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.roomsplits.app.ui.theme.extendedColors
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

/** Palette position per category; General stays neutral. */
private val ExpenseCategory.hueIndex: Int?
    get() = when (this) {
        ExpenseCategory.GENERAL -> null
        ExpenseCategory.RENT, ExpenseCategory.TRANSPORT -> 0
        ExpenseCategory.UTILITIES -> 1
        ExpenseCategory.HOUSEHOLD, ExpenseCategory.TRAVEL -> 2
        ExpenseCategory.DINING -> 3
        ExpenseCategory.ENTERTAINMENT -> 4
        ExpenseCategory.GROCERIES -> 5
        ExpenseCategory.HEALTH -> 6
        ExpenseCategory.SHOPPING -> 7
    }

/** Rounded tile with the category's icon on a soft tint of its hue. Decorative: callers describe it in text. */
@Composable
fun CategoryTile(category: ExpenseCategory, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val extended = MaterialTheme.extendedColors
    val surface = MaterialTheme.colorScheme.surface
    val hue = category.hueIndex?.let { extended.avatarPalette[it] }
    val (container, content) = if (hue == null) {
        MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        hue.copy(alpha = extended.tileTintAlpha).compositeOver(surface) to hue
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size).clip(MaterialTheme.shapes.medium).background(container),
    ) {
        Icon(category.icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.55f))
    }
}
