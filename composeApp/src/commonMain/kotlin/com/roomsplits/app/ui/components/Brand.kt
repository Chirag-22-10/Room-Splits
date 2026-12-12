package com.roomsplits.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.roomsplits.app.ui.theme.extendedColors
import com.roomsplits.app.ui.theme.heroBrush

/** The app's mark: a split arrow on the signature indigo → violet gradient, the same in light and dark. */
@Composable
fun BrandMark(modifier: Modifier = Modifier, size: Dp = 64.dp) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(MaterialTheme.heroBrush),
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.CallSplit,
            contentDescription = null,
            tint = MaterialTheme.extendedColors.onHero,
            modifier = Modifier.size(size * 0.56f),
        )
    }
}
