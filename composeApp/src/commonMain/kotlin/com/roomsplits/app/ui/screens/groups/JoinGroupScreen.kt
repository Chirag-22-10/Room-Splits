package com.roomsplits.app.ui.screens.groups

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.AppTextField
import com.roomsplits.app.ui.components.ErrorBanner
import com.roomsplits.app.ui.components.GroupTile
import com.roomsplits.app.ui.components.PrimaryButton
import com.roomsplits.app.ui.components.SecondaryButton
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.api.InvitePreview
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun JoinGroupScreen(
    code: String?,
    onBack: () -> Unit,
    onOpenGroup: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: JoinGroupViewModel = koinViewModel(key = "join-$code") { parametersOf(code) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is JoinGroupEffect.OpenGroup -> onOpenGroup(effect.groupId)
        }
    }
    JoinGroupContent(state, viewModel::onIntent, onBack, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinGroupContent(
    state: JoinGroupState,
    onIntent: (JoinGroupIntent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Join a group") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.spacing.screen, vertical = MaterialTheme.spacing.lg),
            ) {
                Text(
                    "Enter the invite code someone shared with you, or open their invite link.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AppTextField(
                    value = state.code,
                    onValueChange = { onIntent(JoinGroupIntent.CodeChanged(it)) },
                    label = "Invite code",
                    placeholder = "XXXX-XXXX",
                    leadingIcon = Icons.Outlined.Key,
                    enabled = !state.looking && !state.joining,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        imeAction = ImeAction.Search,
                    ),
                    keyboardActions = KeyboardActions(onSearch = { onIntent(JoinGroupIntent.Lookup) }),
                )
                ErrorBanner(state.error)
                if (state.preview == null) {
                    PrimaryButton(
                        text = "Find group",
                        onClick = { onIntent(JoinGroupIntent.Lookup) },
                        enabled = state.code.isNotBlank(),
                        loading = state.looking,
                    )
                }
                AnimatedVisibility(visible = state.preview != null) {
                    state.preview?.let { preview ->
                        InviteCard(preview, joining = state.joining, onJoin = { onIntent(JoinGroupIntent.Join) })
                    }
                }
            }
        }
    }
}

@Composable
private fun InviteCard(preview: InvitePreview, joining: Boolean, onJoin: () -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(MaterialTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
            ) {
                GroupTile(preview.groupType, size = 56.dp)
                Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs)) {
                    Text(preview.groupName, style = MaterialTheme.typography.titleLarge)
                    val people = if (preview.memberCount == 1) "1 person" else "${preview.memberCount} people"
                    Text(
                        "${preview.invitedBy} invited you · $people",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (preview.alreadyMember) {
                Text("You're already in this group.", style = MaterialTheme.typography.bodyMedium)
                // The group id isn't part of the preview; joining again is harmless and returns it.
                SecondaryButton("Open group", onClick = onJoin)
            } else {
                PrimaryButton("Join ${preview.groupName}", onClick = onJoin, loading = joining)
            }
        }
    }
}
