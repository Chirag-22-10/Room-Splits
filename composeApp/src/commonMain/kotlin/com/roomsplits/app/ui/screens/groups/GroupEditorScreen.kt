package com.roomsplits.app.ui.screens.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.AppTextField
import com.roomsplits.app.ui.components.CurrencyPicker
import com.roomsplits.app.ui.components.ErrorBanner
import com.roomsplits.app.ui.components.PrimaryButton
import com.roomsplits.app.ui.components.SectionHeader
import com.roomsplits.app.ui.components.icon
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.model.GroupType
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun GroupEditorScreen(
    groupId: String?,
    onOpenGroup: (String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GroupEditorViewModel = koinViewModel(key = "group-editor-$groupId") { parametersOf(groupId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is GroupEditorEffect.Created -> onOpenGroup(effect.groupId)
            GroupEditorEffect.Updated -> onDone()
        }
    }
    GroupEditorContent(state, viewModel::onIntent, onClose = onDone, modifier = modifier)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GroupEditorContent(
    state: GroupEditorState,
    onIntent: (GroupEditorIntent) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!state.isEditing) runCatching { nameFocus.requestFocus() } }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(if (state.isEditing) "Edit group" else "New group") },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, contentDescription = "Close") }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                modifier = Modifier
                    .widthIn(max = MaterialTheme.spacing.maxContentWidth)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MaterialTheme.spacing.screen, vertical = MaterialTheme.spacing.lg),
            ) {
                ErrorBanner(state.formError)
                AppTextField(
                    value = state.name,
                    onValueChange = { onIntent(GroupEditorIntent.NameChanged(it)) },
                    label = "Group name",
                    placeholder = "e.g. Flat 4B, Goa trip",
                    error = state.nameError,
                    enabled = !state.saving,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { onIntent(GroupEditorIntent.Save) }),
                    modifier = Modifier.focusRequester(nameFocus),
                )

                SectionHeader("Type")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
                    GroupType.selectable.forEach { type ->
                        FilterChip(
                            selected = state.type == type,
                            onClick = { onIntent(GroupEditorIntent.TypeChanged(type)) },
                            label = { Text(type.label) },
                            leadingIcon = {
                                Icon(type.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            enabled = !state.saving,
                        )
                    }
                }

                SectionHeader("Currency")
                CurrencyPicker(
                    selected = state.currency,
                    onSelect = { onIntent(GroupEditorIntent.CurrencyChanged(it)) },
                    enabled = !state.saving,
                    label = "Group currency",
                )

                if (state.isEditing) {
                    SectionHeader("Settling up")
                    SimplifyDebtsCard(state.simplifyDebts, enabled = !state.saving) {
                        onIntent(GroupEditorIntent.SimplifyDebtsChanged(it))
                    }
                }

                PrimaryButton(
                    text = if (state.isEditing) "Save changes" else "Create group",
                    onClick = { onIntent(GroupEditorIntent.Save) },
                    loading = state.saving,
                    modifier = Modifier.padding(top = MaterialTheme.spacing.sm),
                )
            }
        }
    }
}

@Composable
private fun SimplifyDebtsCard(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    AppCard(Modifier.fillMaxWidth(), onClick = { if (enabled) onChange(!checked) }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
            modifier = Modifier
                .padding(MaterialTheme.spacing.lg)
                .semantics {
                    role = Role.Switch
                    toggleableState = ToggleableState(checked)
                },
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs)) {
                Text("Simplify debts", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Combine debts so everyone settles up with as few payments as possible. " +
                        "Totals stay the same.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
    }
}
