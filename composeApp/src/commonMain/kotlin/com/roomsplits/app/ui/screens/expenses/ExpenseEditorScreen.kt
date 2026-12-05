package com.roomsplits.app.ui.screens.expenses

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.AppTextField
import com.roomsplits.app.ui.components.Avatar
import com.roomsplits.app.ui.components.ErrorBanner
import com.roomsplits.app.ui.components.PrimaryButton
import com.roomsplits.app.ui.components.SectionHeader
import com.roomsplits.app.ui.format.friendly
import com.roomsplits.app.ui.format.localDateFromPickerMillis
import com.roomsplits.app.ui.format.toPickerMillis
import com.roomsplits.app.ui.format.today
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.amountTypography
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun ExpenseEditorScreen(
    groupId: String,
    onClose: (savedOffline: Boolean?) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExpenseEditorViewModel = koinViewModel(key = "expense-editor-$groupId") { parametersOf(groupId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is ExpenseEditorEffect.Saved -> onClose(effect.offline)
        }
    }
    ExpenseEditorContent(state, viewModel::onIntent, onCancel = { onClose(null) }, modifier = modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseEditorContent(
    state: ExpenseEditorState,
    onIntent: (ExpenseEditorIntent) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Add expense") },
                navigationIcon = {
                    IconButton(onClick = onCancel) { Icon(Icons.Outlined.Close, contentDescription = "Cancel") }
                },
                actions = {
                    TextButton(
                        onClick = { onIntent(ExpenseEditorIntent.Save) },
                        enabled =
                        !state.saving && state.group != null,
                    ) {
                        Text("Save")
                    }
                },
            )
        },
    ) { padding ->
        val group = state.group
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            if (group == null) {
                CircularProgressIndicator(Modifier.padding(MaterialTheme.spacing.xxl))
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
                    modifier = Modifier
                        .widthIn(max = MaterialTheme.spacing.maxContentWidth)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = MaterialTheme.spacing.screen, vertical = MaterialTheme.spacing.lg),
                ) {
                    ErrorBanner(state.formError)
                    AppTextField(
                        value = state.description,
                        onValueChange = { onIntent(ExpenseEditorIntent.DescriptionChanged(it)) },
                        label = "Description",
                        placeholder = "Groceries, rent, dinner…",
                        leadingIcon = Icons.Outlined.Description,
                        error = state.errors["description"],
                        enabled = !state.saving,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Next,
                        ),
                    )
                    AmountField(state, onIntent)
                    Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
                        PayerPicker(group, state, onIntent, Modifier.weight(1f))
                        DateField(state, onIntent, Modifier.weight(1f))
                    }
                    ParticipantsCard(group, state, onIntent)
                    PrimaryButton(
                        text = "Save expense",
                        onClick = { onIntent(ExpenseEditorIntent.Save) },
                        loading = state.saving,
                    )
                }
            }
        }
    }
}

@Composable
private fun AmountField(state: ExpenseEditorState, onIntent: (ExpenseEditorIntent) -> Unit) {
    OutlinedTextField(
        value = state.amountText,
        onValueChange = { onIntent(ExpenseEditorIntent.AmountChanged(it)) },
        label = { Text("Amount") },
        placeholder = { Text(if (state.decimals == 0) "0" else "0.00") },
        prefix = { Text(MoneyFormat.symbolOf(state.currency)) },
        suffix = { Text(state.currency) },
        isError = state.errors["amount"] != null,
        supportingText = state.errors["amount"]?.let { { Text(it) } },
        textStyle = MaterialTheme.amountTypography.large,
        singleLine = true,
        enabled = !state.saving,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (state.decimals == 0) KeyboardType.Number else KeyboardType.Decimal,
            imeAction = ImeAction.Done,
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PayerPicker(
    group: Group,
    state: ExpenseEditorState,
    onIntent: (ExpenseEditorIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val payer = group.members.firstOrNull { it.id == state.paidBy }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = {
        expanded = it && !state.saving
    }, modifier = modifier) {
        OutlinedTextField(
            value = payer?.let { group.displayName(it.id, state.currentMemberId) }.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text("Paid by") },
            isError = state.errors["payers"] != null,
            supportingText = state.errors["payers"]?.let { { Text(it) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            group.members.forEach { member ->
                DropdownMenuItem(
                    text = { Text(group.displayName(member.id, state.currentMemberId)) },
                    leadingIcon = { Avatar(member.name) },
                    onClick = {
                        onIntent(ExpenseEditorIntent.PaidByChanged(member.id))
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(
    state: ExpenseEditorState,
    onIntent: (ExpenseEditorIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var picking by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            value = state.date.friendly(today()),
            onValueChange = {},
            readOnly = true,
            label = { Text("Date") },
            leadingIcon = { Icon(Icons.Outlined.CalendarMonth, contentDescription = null) },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        )
        // Read-only fields still swallow taps, so an invisible layer on top opens the picker.
        Box(
            Modifier
                .matchParentSize()
                .clickable(enabled = !state.saving, onClickLabel = "Change date") { picking = true },
        )
    }
    if (picking) {
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = state.date.toPickerMillis())
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        onIntent(ExpenseEditorIntent.DateChanged(localDateFromPickerMillis(it)))
                    }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { DatePicker(pickerState) }
    }
}

@Composable
private fun ParticipantsCard(group: Group, state: ExpenseEditorState, onIntent: (ExpenseEditorIntent) -> Unit) {
    val shares = state.shares
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = MaterialTheme.spacing.sm)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = MaterialTheme.spacing.lg, end = MaterialTheme.spacing.xs),
            ) {
                SectionHeader("Split equally between", Modifier.weight(1f))
                val everyone = state.participants.size == group.members.size
                TextButton(onClick = {
                    onIntent(ExpenseEditorIntent.AllParticipantsToggled)
                }, enabled = !state.saving) {
                    Text(if (everyone) "Clear" else "Everyone")
                }
            }
            group.members.forEach { member ->
                val checked = member.id in state.participants
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(
                            value = checked,
                            enabled = !state.saving,
                            role = Role.Checkbox,
                            onValueChange = { onIntent(ExpenseEditorIntent.ParticipantToggled(member.id)) },
                        )
                        .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.xs),
                ) {
                    Checkbox(checked = checked, onCheckedChange = null)
                    Avatar(member.name)
                    Text(
                        group.displayName(member.id, state.currentMemberId),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    shares[member.id]?.let { amount ->
                        Text(
                            MoneyFormat.display(Money(amount, state.currency)),
                            style = MaterialTheme.amountTypography.small,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            state.errors["splits"]?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(
                        horizontal = MaterialTheme.spacing.lg,
                        vertical = MaterialTheme.spacing.xs,
                    ),
                )
            }
        }
    }
}

/** "You" for the signed-in user, otherwise the member's name. */
fun Group.displayName(memberId: String, myMemberId: String?): String =
    if (memberId == myMemberId) "You" else members.firstOrNull { it.id == memberId }?.name ?: "Former member"
