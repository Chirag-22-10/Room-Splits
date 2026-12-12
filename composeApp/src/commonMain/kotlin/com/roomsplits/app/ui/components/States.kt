package com.roomsplits.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.roomsplits.app.ui.theme.spacing

/**
 * Something went wrong and there's nothing saved to show instead. Offline gets its own wording, because
 * it's the common case and the fix (reconnect, try again) is different from a real error.
 */
@Composable
fun ErrorState(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    offline: Boolean = false,
    title: String = if (offline) "You're offline" else "Something went wrong",
) {
    EmptyState(
        icon = if (offline) Icons.Outlined.CloudOff else Icons.Outlined.ErrorOutline,
        title = title,
        message = message,
        modifier = modifier,
        action = "Try again" to onRetry,
    )
}

/**
 * Placeholder cards shaped like the content that's coming, gently pulsing. They feel faster than a spinner
 * and keep the layout from jumping when the data arrives. Screen readers hear a single "Loading".
 */
@Composable
fun SkeletonList(modifier: Modifier = Modifier, rows: Int = 5, leadingSize: Dp = 44.dp) {
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.45f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 800), RepeatMode.Reverse),
        label = "skeleton-alpha",
    )
    val block = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = MaterialTheme.spacing.maxContentWidth)
            .padding(horizontal = MaterialTheme.spacing.screen, vertical = MaterialTheme.spacing.md)
            .semantics { contentDescription = "Loading" },
    ) {
        repeat(rows) { index ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(MaterialTheme.spacing.lg)
                    .alpha(pulse),
            ) {
                Box(Modifier.size(leadingSize).clip(MaterialTheme.shapes.medium).background(block))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
                    // Varying widths look like real text rather than a grid of bars.
                    Box(
                        Modifier.fillMaxWidth(
                            if (index % 2 ==
                                0
                            ) {
                                0.6f
                            } else {
                                0.45f
                            },
                        ).height(14.dp).clip(CircleShape).background(block),
                    )
                    Box(Modifier.fillMaxWidth(0.35f).height(10.dp).clip(CircleShape).background(block))
                }
                Box(Modifier.size(width = 56.dp, height = 14.dp).clip(CircleShape).background(block))
            }
        }
    }
}

/** A centred skeleton for full screens that are still loading. */
@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) { SkeletonList() }
}
