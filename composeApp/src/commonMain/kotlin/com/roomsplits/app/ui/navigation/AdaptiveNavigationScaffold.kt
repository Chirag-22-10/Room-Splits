package com.roomsplits.app.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Wide windows (tablets, desktop browsers) get a side rail; phones get a bottom bar. */
private val RailBreakpoint = 840.dp

@Composable
fun AdaptiveNavigationScaffold(
    showNavigation: Boolean,
    selected: TopLevelDestination?,
    onSelect: (TopLevelDestination) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    // Moving (not recreating) the content keeps screen state when the window crosses the breakpoint.
    val currentContent by rememberUpdatedState(content)
    val movableContent = remember { movableContentOf { currentContent() } }

    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth >= RailBreakpoint) {
            Row(Modifier.fillMaxSize()) {
                // Always composed (just animated), so the content after it never changes slot.
                AnimatedVisibility(showNavigation, enter = expandHorizontally(), exit = shrinkHorizontally()) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        TopLevelDestination.entries.forEach { destination ->
                            NavigationRailItem(
                                selected = destination == selected,
                                onClick = { onSelect(destination) },
                                icon = { DestinationIcon(destination, destination == selected) },
                                label = { Text(destination.label) },
                            )
                        }
                    }
                }
                Box(Modifier.weight(1f)) { movableContent() }
            }
        } else {
            Scaffold(
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    AnimatedVisibility(showNavigation, enter = expandVertically(), exit = shrinkVertically()) {
                        NavigationBar {
                            TopLevelDestination.entries.forEach { destination ->
                                NavigationBarItem(
                                    selected = destination == selected,
                                    onClick = { onSelect(destination) },
                                    icon = { DestinationIcon(destination, destination == selected) },
                                    label = { Text(destination.label) },
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.padding(padding).consumeWindowInsets(padding)) { movableContent() }
            }
        }
    }
}

@Composable
private fun DestinationIcon(destination: TopLevelDestination, selected: Boolean) {
    Icon(if (selected) destination.selectedIcon else destination.icon, contentDescription = null)
}
