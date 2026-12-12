package com.roomsplits.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roomsplits.app.ui.theme.extendedColors
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member

val GroupType.icon: ImageVector
    get() = when (this) {
        GroupType.HOME -> Icons.Outlined.Home
        GroupType.TRIP -> Icons.Outlined.Flight
        GroupType.COUPLE -> Icons.Outlined.Favorite
        GroupType.OTHER -> Icons.Outlined.Groups
        GroupType.DIRECT -> Icons.Outlined.Person
    }

/** Palette position per group type, so each type keeps its own hue. */
private val GroupType.hueIndex: Int
    get() = when (this) {
        GroupType.HOME -> 0
        GroupType.TRIP -> 1
        GroupType.COUPLE -> 3
        GroupType.OTHER -> 2
        GroupType.DIRECT -> 4
    }

/** Rounded tile with the group type's icon on a soft tint of the type's hue. */
@Composable
fun GroupTile(type: GroupType, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val extended = MaterialTheme.extendedColors
    val hue = extended.avatarPalette[type.hueIndex]
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(MaterialTheme.shapes.medium)
            .background(hue.copy(alpha = extended.tileTintAlpha).compositeOver(MaterialTheme.colorScheme.surface)),
    ) {
        Icon(type.icon, contentDescription = null, tint = hue, modifier = Modifier.size(size * 0.5f))
    }
}

/** Overlapping avatars for the first few members, then "+n". */
@Composable
fun MemberStack(members: List<Member>, modifier: Modifier = Modifier, max: Int = 4, size: Dp = 24.dp) {
    val shown = members.take(max)
    val extra = members.size - shown.size
    val ring = MaterialTheme.colorScheme.surfaceContainerLow
    Row(
        // Negative spacing overlaps the avatars without leaving unused width behind them.
        horizontalArrangement = Arrangement.spacedBy(-(size / 3)),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clearAndSetSemantics {
            contentDescription = "${members.size} members: ${members.joinToString { it.name }}"
        },
    ) {
        shown.forEach { member ->
            Avatar(name = member.name, size = size, modifier = Modifier.border(2.dp, ring, CircleShape))
        }
        if (extra > 0) {
            Text(
                "+$extra",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = size / 3 + 4.dp),
            )
        }
    }
}
