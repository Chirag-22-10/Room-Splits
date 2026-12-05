package com.roomsplits.app.ui.screens.settle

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.AppTextField
import com.roomsplits.app.ui.components.Avatar
import com.roomsplits.app.ui.components.ErrorBanner
import com.roomsplits.app.ui.components.PrimaryButton
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.screens.expenses.displayName
import com.roomsplits.app.ui.theme.amountTypography
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.money.MoneyFormat
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Common ways people pay each other back; the note covers anything else. */
private val METHODS = listOf("Cash", "UPI", "Bank transfer", "Card")

@Composable
fun SettleUpScreen(
    groupId: String,
    prefill: SettleUpPrefill,
    onClose: (message: String?) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettleUpViewModel = koinViewModel(key = "settle-$groupId-$prefill") { parametersOf(groupId, prefill) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is SettleUpEffect.Recorded -> onClose(effect.message)
        }
    }
    SettleUpContent(state, viewModel::onIntent, onCancel = { onClose(null) }, modifier = modifier)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettleUpContent(
    state: SettleUpState,
    onIntent: (SettleUpIntent) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Settle up") },
                navigationIcon = {
                    IconButton(onClick = onCancel) { Icon(Icons.Outlined.Close, contentDescription = "Cancel") }
                },
            )
        },
    ) { padding ->
        val group = state.group
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            if (group == null) {
                CircularProgressIndicator(Modifier.padding(MaterialTheme.spacing.xxl))
                return@Box
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MaterialTheme.spacing.screen, vertical = MaterialTheme.spacing.lg),
            ) {
                ErrorBanner(state.formError)
                AppCard(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(MaterialTheme.spacing.lg),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
                    ) {
                        MemberPicker(
                            "Paid by",
                            group,
                            state.from,
                            state.myMemberId,
                            state.errors["from"],
                            !state.saving,
                        ) {
                            onIntent(SettleUpIntent.FromChanged(it))
                        }
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            IconButton(onClick = { onIntent(SettleUpIntent.Swap) }, enabled = !state.saving) {
                                Icon(Icons.Outlined.SwapVert, contentDescription = "Swap who paid and who was paid")
                            }
                        }
                        MemberPicker("Paid to", group, state.to, state.myMemberId, state.errors["to"], !state.saving) {
                            onIntent(SettleUpIntent.ToChanged(it))
                        }
                    }
                }
                Outstanding(group, state, onIntent)
                OutlinedTextField(
                    value = state.amountText,
                    onValueChange = { onIntent(SettleUpIntent.AmountChanged(it)) },
                    label = { Text("Amount") },
                    prefix = { Text(MoneyFormat.symbolOf(state.currency)) },
                    suffix = { Text(state.currency) },
                    isError = state.errors["amount"] != null,
                    supportingText = state.errors["amount"]?.let { { Text(it) } },
                    textStyle = MaterialTheme.amountTypography.large,
                    singleLine = true,
                    enabled = !state.saving,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (state.decimals == 0) KeyboardType.Number else KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                    ),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("How was it paid?", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
                    METHODS.forEach { method ->
                        FilterChip(
                            selected = state.method == method,
                            onClick = { onIntent(SettleUpIntent.MethodChanged(method.takeIf { it != state.method })) },
                            label = { Text(method) },
                            enabled = !state.saving,
                        )
                    }
                }
                AppTextField(
                    value = state.note,
                    onValueChange = { onIntent(SettleUpIntent.NoteChanged(it)) },
                    label = "Note (optional)",
                    placeholder = "December rent, UPI ref…",
                    error = state.errors["note"],
                    enabled = !state.saving,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                )
                PrimaryButton("Record payment", onClick = { onIntent(SettleUpIntent.Save) }, loading = state.saving)
            }
        }
    }
}

/** "Rahul owes you ₹57.50" with one-tap full or half amounts, so partial payments are easy. */
@Composable
private fun Outstanding(group: Group, state: SettleUpState, onIntent: (SettleUpIntent) -> Unit) {
    val from = state.from ?: return
    val to = state.to ?: return
    val owed = state.outstanding
    val payer = group.displayName(from, state.myMemberId)
    val payee = if (to == state.myMemberId) "you" else group.displayName(to, state.myMemberId)
    val verb = if (from == state.myMemberId) "owe" else "owes"
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs)) {
        Text(
            if (owed == null) {
                "$payer ${if (from == state.myMemberId) "don't" else "doesn't"} owe $payee anything right now."
            } else {
                "$payer $verb $payee ${MoneyFormat.display(Money(owed, state.currency))}"
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (owed != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
                AssistChip(onClick = { onIntent(SettleUpIntent.UseOutstanding(1)) }, label = { Text("Full amount") })
                AssistChip(onClick = { onIntent(SettleUpIntent.UseOutstanding(2)) }, label = { Text("Half") })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MemberPicker(
    label: String,
    group: Group,
    selected: String?,
    myMemberId: String?,
    error: String?,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it && enabled }) {
        OutlinedTextField(
            value = selected?.let { group.displayName(it, myMemberId) }.orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            leadingIcon = selected?.let { id ->
                { Avatar(group.members.firstOrNull { it.id == id }?.name ?: "?", size = 28.dp) }
            },
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            group.members.forEach { member ->
                DropdownMenuItem(
                    text = { Text(group.displayName(member.id, myMemberId)) },
                    leadingIcon = { Avatar(member.name, size = 28.dp) },
                    onClick = {
                        onSelect(member.id)
                        expanded = false
                    },
                )
            }
        }
    }
}
