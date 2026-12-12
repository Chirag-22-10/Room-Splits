package com.roomsplits.app.ui.screens.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.platform.rememberContactPicker
import com.roomsplits.app.platform.rememberShareText
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.AppTextField
import com.roomsplits.app.ui.components.Avatar
import com.roomsplits.app.ui.components.SecondaryButton
import com.roomsplits.app.ui.components.SectionHeader
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.validation.InviteCodes
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun AddPeopleScreen(
    groupId: String?,
    onClose: (message: String?) -> Unit,
    onOpenFriend: (key: String, message: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AddPeopleViewModel = koinViewModel(key = "add-people-$groupId") { parametersOf(groupId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is AddPeopleEffect.Done -> effect.openFriendKey?.let { onOpenFriend(it, effect.message) }
                ?: onClose(effect.message)

            is AddPeopleEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
        }
    }
    val pickContacts = rememberContactPicker { picked ->
        if (picked.isNotEmpty()) viewModel.onIntent(AddPeopleIntent.ContactsPicked(picked.map { it.toCandidate() }))
    }
    AddPeopleContent(
        state,
        viewModel::onIntent,
        onCancel = { onClose(null) },
        snackbarHostState,
        modifier,
        // Hidden where the platform has no contact picker (e.g. desktop browsers): typing still works.
        contactsButton = pickContacts?.let { pick ->
            {
                SecondaryButton(
                    "Choose from contacts",
                    onClick = pick,
                    leadingIcon = Icons.Outlined.Contacts,
                    enabled = !state.saving,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddPeopleContent(
    state: AddPeopleState,
    onIntent: (AddPeopleIntent) -> Unit,
    onCancel: () -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
    contactsButton: (@Composable () -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(if (state.isFriendMode) "Add friends" else "Add people") },
                navigationIcon = {
                    IconButton(onClick = onCancel) { Icon(Icons.Outlined.Close, contentDescription = "Cancel") }
                },
                actions = {
                    TextButton(onClick = { onIntent(AddPeopleIntent.Save) }, enabled = state.canSave) {
                        Text(
                            if (state.saving) {
                                "Adding…"
                            } else if (state.selected.isEmpty()) {
                                "Add"
                            } else {
                                "Add (${state.selected.size})"
                            },
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                contentPadding = PaddingValues(
                    horizontal = MaterialTheme.spacing.screen,
                    vertical = MaterialTheme.spacing.md,
                ),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
                modifier = Modifier.widthIn(max = MaterialTheme.spacing.maxContentWidth).fillMaxSize(),
            ) {
                item(key = "search") {
                    AppTextField(
                        value = state.query,
                        onValueChange = { onIntent(AddPeopleIntent.QueryChanged(it)) },
                        label = "Name or email",
                        placeholder = "Search, or type someone new",
                        leadingIcon = Icons.Outlined.Search,
                        enabled = !state.saving,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = {
                            state.typedCandidate?.let { onIntent(AddPeopleIntent.Toggle(it)) }
                        }),
                    )
                }
                contactsButton?.let { button -> item(key = "contacts") { button() } }
                if (state.selected.isNotEmpty()) {
                    item(key = "selected") {
                        Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs)) {
                            SectionHeader("Adding")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
                                state.selected.forEach { person ->
                                    InputChip(
                                        selected = true,
                                        onClick = { onIntent(AddPeopleIntent.Toggle(person)) },
                                        label = { Text(person.name) },
                                        avatar = { Avatar(person.name, size = 24.dp) },
                                        trailingIcon = {
                                            Icon(
                                                Icons.Outlined.Close,
                                                contentDescription = "Remove ${person.name}",
                                                Modifier.size(18.dp),
                                            )
                                        },
                                        enabled = !state.saving,
                                    )
                                }
                            }
                            // Errors stay next to the person they're about, not in a pop-up.
                            state.selected.forEach { person ->
                                state.errors[person.key]?.let {
                                    Text(
                                        "${person.name}: $it",
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        }
                    }
                }
                state.typedCandidate?.let { typed ->
                    item(key = "typed") {
                        PersonRow(
                            typed,
                            checked = false,
                            enabled = !state.saving,
                            subtitle =
                            typed.email?.let { "Add by email · linked if they use Room Splits" }
                                ?: "Add as a new person",
                            title = "Add “${typed.email ?: typed.name}”",
                            onToggle = { onIntent(AddPeopleIntent.Toggle(typed)) },
                        )
                    }
                }
                val suggestions = state.suggestions
                if (suggestions.isNotEmpty()) {
                    item(key = "suggestions-header") {
                        SectionHeader(if (state.query.isBlank()) "People you split with" else "Matches")
                    }
                    items(suggestions, key = { it.key }) { person ->
                        PersonRow(
                            person,
                            checked = false,
                            enabled = !state.saving,
                            subtitle =
                            person.email ?: person.phone
                                ?: if (person.onRoomSplits) "On Room Splits" else "Not on Room Splits yet",
                            onToggle = { onIntent(AddPeopleIntent.Toggle(person)) },
                        )
                    }
                }
                if (!state.isFriendMode) {
                    item(key = "invite") {
                        InviteCard(state, onIntent, onCopy = {
                            scope.launch { snackbarHostState.showSnackbar("Invite link copied") }
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonRow(
    person: Candidate,
    checked: Boolean,
    enabled: Boolean,
    subtitle: String,
    onToggle: () -> Unit,
    title: String = person.name,
) {
    AppCard(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
                .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.md),
        ) {
            if (person.source == Candidate.Source.Typed) {
                Icon(
                    Icons.Outlined.PersonAdd,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp).padding(8.dp),
                )
            } else {
                Avatar(person.name)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Checkbox(checked = checked, onCheckedChange = null)
        }
    }
}

/** For people who aren't in your contacts: share a link or code instead. */
@Composable
private fun InviteCard(state: AddPeopleState, onIntent: (AddPeopleIntent) -> Unit, onCopy: () -> Unit) {
    val share = rememberShareText()
    AppCard(Modifier.fillMaxWidth().padding(top = MaterialTheme.spacing.md)) {
        Column(
            Modifier.padding(MaterialTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
        ) {
            Text("Invite with a link", style = MaterialTheme.typography.titleMedium)
            Text(
                "Anyone with the link or code can join after signing in.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val invite = state.invite
            if (invite == null) {
                SecondaryButton(
                    if (state.loadingInvite) "Getting link…" else "Get invite link",
                    onClick = { onIntent(AddPeopleIntent.LoadInvite) },
                    leadingIcon = Icons.Outlined.Link,
                    enabled = !state.loadingInvite,
                )
            } else {
                Text("Code ${InviteCodes.format(invite.code)}", style = MaterialTheme.typography.titleLarge)
                val groupName = state.group?.name.orEmpty()
                SecondaryButton(
                    "Share invite",
                    onClick = {
                        val text = "Join \"$groupName\" on Room Splits: ${invite.url} (code ${InviteCodes.format(
                            invite.code,
                        )})"
                        // Platforms without a share sheet copy it instead.
                        if (!share(text)) onCopy()
                    },
                    leadingIcon = Icons.Outlined.Link,
                )
            }
        }
    }
}
