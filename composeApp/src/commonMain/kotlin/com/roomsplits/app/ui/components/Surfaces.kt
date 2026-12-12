package com.roomsplits.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roomsplits.app.ui.theme.extendedColors
import com.roomsplits.app.ui.theme.heroBrush
import com.roomsplits.app.ui.theme.spacing

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    if (onClick != null) {
        Card(
            onClick = onClick,
            modifier = modifier,
            shape = MaterialTheme.shapes.large,
            colors = colors,
            content = content,
        )
    } else {
        Card(modifier = modifier, shape = MaterialTheme.shapes.large, colors = colors, content = content)
    }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = MaterialTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        action?.invoke()
    }
}

/** Initials avatar whose colour is stable for a given name. */
@Composable
fun Avatar(name: String, modifier: Modifier = Modifier, size: Dp = 40.dp, background: Color? = null) {
    val extended = MaterialTheme.extendedColors
    val palette = extended.avatarPalette
    val hue = remember(name, palette) { palette[avatarColorIndex(name, palette.size)] }
    // Tinted by default (a soft wash with the initials in the full colour); solid when a colour is given.
    val fill =
        background ?: hue.copy(alpha = extended.tileTintAlpha * 1.5f).compositeOver(MaterialTheme.colorScheme.surface)
    val ink = if (background != null) Color.White else hue
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(fill)
            .clearAndSetSemantics { contentDescription = name },
    ) {
        Text(
            text = initials(name),
            color = ink,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.38f).sp,
            fontFamily = MaterialTheme.typography.labelLarge.fontFamily,
        )
    }
}

internal fun initials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> "${parts.first().first()}${parts.last().first()}".uppercase()
    }
}

internal fun avatarColorIndex(name: String, paletteSize: Int): Int =
    name.trim().lowercase().fold(7) { hash, c -> hash * 31 + c.code }.mod(paletteSize)

/**
 * The signature card: the brand gradient behind a headline balance. Content should use
 * `extendedColors.onHero` / `onHeroMuted`, which stay readable on the gradient in light and dark mode.
 */
@Composable
fun HeroCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.heroBrush),
        content = content,
    )
}
