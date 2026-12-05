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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.AppTextField
import com.roomsplits.app.ui.components.Avatar
import com.roomsplits.app.ui.components.CategoryTile
import com.roomsplits.app.ui.components.ErrorBanner
import com.roomsplits.app.ui.components.PrimaryButton
import com.roomsplits.app.ui.components.SectionHeader
import com.roomsplits.app.ui.format.friendly
import com.roomsplits.app.ui.format.localDateFromPickerMillis
import com.roomsplits.app.ui.format.toPickerMillis
import com.roomsplits.app.ui.format.today
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.amountTypography
import com.roomsplits.app.ui.theme.extendedColors
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.model.Currencies
import com.roomsplits.shared.model.ExpenseCategory
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import com.roomsplits.shared.split.SplitMode
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun ExpenseEditorScreen(
    groupId: String,
    expenseId: String?,
    onClose: (savedOffline: Boolean?) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ExpenseEditorViewModel = koinViewModel(key = "expense-editor-$groupId-$expenseId") {
        parametersOf(groupId, expenseId)
    },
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
                title = { Text(if (state.isEditing) "Edit expense" else "Add expense") },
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
                    Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
                        CategoryButton(state, onIntent, Modifier.padding(top = MaterialTheme.spacing.sm))
                        AppTextField(
                            value = state.description,
                            onValueChange = { onIntent(ExpenseEditorIntent.DescriptionChanged(it)) },
                            label = "Description",
                            placeholder = "Groceries, rent, dinner…",
                            error = state.errors["description"],
                            enabled = !state.saving,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    AmountField(state, onIntent)
                    Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md)) {
                        PayerPicker(group, state, onIntent, Modifier.weight(1f))
                        DateField(state, onIntent, Modifier.weight(1f))
                    }
                    if (state.multiplePayers) PayersCard(group, state, onIntent)
                    SplitCard(group, state, onIntent)
                    PrimaryButton(
                        text = if (state.isEditing) "Save changes" else "Save expense",
                        onClick = { onIntent(ExpenseEditorIntent.Save) },
                        loading = state.saving,
                    )
                }
            }
        }
    }
}

/** The category tile; tapping it lists every category. Follows the description until one is picked. */
@Composable
private fun CategoryButton(
    state: ExpenseEditorState,
    onIntent: (ExpenseEditorIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        CategoryTile(
            state.category,
            size = 56.dp,
            modifier = Modifier
                .clip(MaterialTheme.shapes.medium)
                .clickable(enabled = !state.saving, role = Role.Button, onClickLabel = "Change category") {
                    open = true
                }
                .semantics { contentDescription = "Category: ${state.category.label}" },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ExpenseCategory.entries.forEach { category ->
                DropdownMenuItem(
                    text = { Text(category.label) },
                    leadingIcon = { CategoryTile(category, size = 32.dp) },
                    trailingIcon = if (category == state.category) {
                        { Icon(Icons.Outlined.Check, contentDescription = "Selected") }
                    } else {
                        null
                    },
                    onClick = {
                        onIntent(ExpenseEditorIntent.CategoryChanged(category))
                        open = false
                    },
                )
            }
        }
    }
}

/** The amount's currency; tap to pick another (e.g. a hotel paid in baht on a trip). */
@Composable
private fun CurrencyButton(currency: String, enabled: Boolean, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { open = true },
            enabled = enabled,
            modifier = Modifier.semantics {
                contentDescription =
                    "Currency: $currency. Change currency"
            },
        ) {
            Text(currency, style = MaterialTheme.typography.titleMedium)
            Icon(Icons.Outlined.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Currencies.all.forEach { info ->
                DropdownMenuItem(
                    text = { Text("${info.code} · ${info.name}") },
                    trailingIcon = { Text(info.symbol, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    onClick = {
                        onSelect(info.code)
                        open = false
                    },
                )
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
        trailingIcon = {
            CurrencyButton(state.currency, enabled = !state.saving) {
                onIntent(ExpenseEditorIntent.CurrencyChanged(it))
            }
        },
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
            value = if (state.multiplePayers) {
                "Multiple people"
            } else {
                payer?.let { group.displayName(it.id, state.currentMemberId) }.orEmpty()
            },
            onValueChange = {},
            readOnly = true,
            label = { Text("Paid by") },
            isError = state.errors["payers"] != null,
            // With several payers the error shows in the payers card instead.
            supportingText = state.errors["payers"]?.takeIf { !state.multiplePayers }?.let { { Text(it) } },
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
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Multiple people") },
                leadingIcon = { Icon(Icons.Outlined.Groups, contentDescription = null) },
                onClick = {
                    onIntent(ExpenseEditorIntent.MultiplePayersChanged(true))
                    expanded = false
                },
            )
        }
    }
}

@Composable
private fun PayersCard(group: Group, state: ExpenseEditorState, onIntent: (ExpenseEditorIntent) -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = MaterialTheme.spacing.sm)) {
            SectionHeader(
                "Who paid",
                Modifier.padding(horizontal = MaterialTheme.spacing.lg),
                action = {
                    TextButton(
                        onClick = { onIntent(ExpenseEditorIntent.MultiplePayersChanged(false)) },
                        enabled = !state.saving,
                    ) { Text("One person paid") }
                },
            )
            group.members.forEach { member ->
                val name = group.displayName(member.id, state.currentMemberId)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.xs),
                ) {
                    MemberLabel(group, member.id, state, Modifier.weight(1f))
                    OutlinedTextField(
                        value = state.paidTexts[member.id].orEmpty(),
                        onValueChange = { onIntent(ExpenseEditorIntent.PaidAmountChanged(member.id, it)) },
                        placeholder = { Text("0") },
                        prefix = { Text(MoneyFormat.symbolOf(state.currency)) },
                        singleLine = true,
                        enabled = !state.saving,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.End),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (state.decimals == 0) KeyboardType.Number else KeyboardType.Decimal,
                            imeAction = ImeAction.Next,
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .width(132.dp)
                            .semantics { contentDescription = "Amount $name paid" },
                    )
                }
            }
            StatusLine(state.errors["payers"], state.payerProgress)
        }
    }
}

/** A field error if there is one, otherwise the live progress, coloured by how it's going. */
@Composable
private fun StatusLine(error: String?, progress: SplitProgress?) {
    if (error == null && progress == null) return
    val color = when {
        error != null || progress?.status == SplitProgress.Status.Over -> MaterialTheme.colorScheme.error
        progress?.status == SplitProgress.Status.Complete -> MaterialTheme.extendedColors.positive
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        error ?: progress?.text.orEmpty(),
        color = color,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.sm)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SplitCard(group: Group, state: ExpenseEditorState, onIntent: (ExpenseEditorIntent) -> Unit) {
    AppCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = MaterialTheme.spacing.sm)) {
            SectionHeader(
                "Split",
                Modifier.padding(horizontal = MaterialTheme.spacing.lg),
                action = if (state.splitMode == SplitMode.EQUAL) {
                    {
                        val everyone = state.participants.size == group.members.size
                        TextButton(
                            onClick = { onIntent(ExpenseEditorIntent.AllParticipantsToggled) },
                            enabled = !state.saving,
                        ) { Text(if (everyone) "Clear" else "Everyone") }
                    }
                } else {
                    null
                },
            )
            SingleChoiceSegmentedButtonRow(
                Modifier.fillMaxWidth().padding(
                    horizontal = MaterialTheme.spacing.lg,
                    vertical = MaterialTheme.spacing.xs,
                ),
            ) {
                SplitMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = state.splitMode == mode,
                        onClick = { onIntent(ExpenseEditorIntent.SplitModeChanged(mode)) },
                        shape = SegmentedButtonDefaults.itemShape(index, SplitMode.entries.size),
                        enabled = !state.saving,
                        icon = {},
                        label = { Text(mode.label, maxLines = 1) },
                    )
                }
            }
            Text(
                state.splitMode.hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.xs),
            )
            group.members.forEach { member ->
                if (state.splitMode == SplitMode.EQUAL) {
                    EqualRow(group, member.id, state, onIntent)
                } else {
                    ValueRow(group, member.id, state, onIntent)
                }
            }
            StatusLine(state.errors["splits"], state.splitProgress)
        }
    }
}

@Composable
private fun EqualRow(
    group: Group,
    memberId: String,
    state: ExpenseEditorState,
    onIntent: (ExpenseEditorIntent) -> Unit,
) {
    val checked = memberId in state.participants
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = !state.saving,
                role = Role.Checkbox,
                onValueChange = { onIntent(ExpenseEditorIntent.ParticipantToggled(memberId)) },
            )
            .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.xs),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        MemberLabel(group, memberId, state, Modifier.weight(1f))
        state.shares[memberId]?.let { ShareAmount(it, state.currency) }
    }
}

@Composable
private fun ValueRow(
    group: Group,
    memberId: String,
    state: ExpenseEditorState,
    onIntent: (ExpenseEditorIntent) -> Unit,
) {
    val name = group.displayName(memberId, state.currentMemberId)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.lg, vertical = MaterialTheme.spacing.xs),
    ) {
        Column(Modifier.weight(1f)) {
            MemberLabel(group, memberId, state)
            // Percent and shares show the money each value works out to.
            if (state.splitMode != SplitMode.EXACT) {
                state.shares[memberId]?.let {
                    Text(
                        MoneyFormat.display(Money(it, state.currency)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 52.dp),
                    )
                }
            }
        }
        OutlinedTextField(
            value = state.splitText(memberId),
            onValueChange = { onIntent(ExpenseEditorIntent.SplitValueChanged(memberId, it)) },
            placeholder = { Text("0") },
            prefix = if (state.splitMode == SplitMode.EXACT) {
                { Text(MoneyFormat.symbolOf(state.currency)) }
            } else {
                null
            },
            suffix = when (state.splitMode) {
                SplitMode.PERCENT -> {
                    { Text("%") }
                }

                SplitMode.SHARES -> {
                    { Text("×") }
                }

                else -> null
            },
            singleLine = true,
            enabled = !state.saving,
            textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.End),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (state.valueDecimals() == 0) KeyboardType.Number else KeyboardType.Decimal,
                imeAction = ImeAction.Next,
            ),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .width(132.dp)
                .semantics { contentDescription = "${state.splitMode.label} for $name" },
        )
    }
}

@Composable
private fun MemberLabel(group: Group, memberId: String, state: ExpenseEditorState, modifier: Modifier = Modifier) {
    val member = group.members.first { it.id == memberId }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        modifier = modifier,
    ) {
        Avatar(member.name)
        Text(group.displayName(memberId, state.currentMemberId), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ShareAmount(amount: Long, currency: String) {
    Text(
        MoneyFormat.display(Money(amount, currency)),
        style = MaterialTheme.amountTypography.small,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private val SplitMode.label: String
    get() = when (this) {
        SplitMode.EQUAL -> "Equally"
        SplitMode.EXACT -> "Exact"
        SplitMode.PERCENT -> "Percent"
        SplitMode.SHARES -> "Shares"
    }

private val SplitMode.hint: String
    get() = when (this) {
        SplitMode.EQUAL -> "Everyone ticked pays the same."
        SplitMode.EXACT -> "Enter what each person owes. It must add up to the total."
        SplitMode.PERCENT -> "Enter each person's percentage. It must add up to 100%."
        SplitMode.SHARES -> "Bigger room? Give it 2 shares. People pay in proportion to their shares."
    }

/** "You" for the signed-in user, otherwise the member's name. */
fun Group.displayName(memberId: String, myMemberId: String?): String =
    if (memberId == myMemberId) "You" else members.firstOrNull { it.id == memberId }?.name ?: "Former member"
