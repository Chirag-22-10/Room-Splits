package com.roomsplits.app.ui.screens.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.components.AppCard
import com.roomsplits.app.ui.components.AppTextField
import com.roomsplits.app.ui.components.Avatar
import com.roomsplits.app.ui.components.PrimaryButton
import com.roomsplits.app.ui.components.SectionHeader
import com.roomsplits.app.ui.components.TertiaryButton
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.extendedColors
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.model.Currencies
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AccountScreen(modifier: Modifier = Modifier, viewModel: AccountViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            is AccountEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
        }
    }
    AccountContent(state, viewModel::onIntent, snackbarHostState, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountContent(
    state: AccountState,
    onIntent: (AccountIntent) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text("Account") }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
                modifier = Modifier
                    .widthIn(max = MaterialTheme.spacing.maxContentWidth)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = MaterialTheme.spacing.screen, vertical = MaterialTheme.spacing.lg),
            ) {
                ProfileHeader(state)

                SectionHeader("Profile")
                AppTextField(
                    value = state.name,
                    onValueChange = { onIntent(AccountIntent.NameChanged(it)) },
                    label = "Name",
                    leadingIcon = Icons.Outlined.Person,
                    error = state.nameError,
                    enabled = !state.saving,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done,
                    ),
                )
                CurrencyPicker(
                    selected = state.currency,
                    enabled = !state.saving,
                    onSelect = { onIntent(AccountIntent.CurrencyChanged(it)) },
                )
                Text(
                    "New groups start in this currency, and your totals are shown in it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PrimaryButton(
                    text = "Save changes",
                    onClick = { onIntent(AccountIntent.Save) },
                    enabled = state.dirty,
                    loading = state.saving,
                )

                SectionHeader("About")
                AboutCard(state, onCheckServer = { onIntent(AccountIntent.CheckServer) })

                Spacer(Modifier.padding(top = MaterialTheme.spacing.sm))
                OutlinedButton(
                    onClick = { onIntent(AccountIntent.LogOut) },
                    enabled = !state.loggingOut,
                    shape = MaterialTheme.shapes.medium,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text("Log out", modifier = Modifier.padding(start = MaterialTheme.spacing.sm))
                }
            }
        }
    }
}

@Composable
private fun ProfileHeader(state: AccountState) {
    val user = state.user
    AppCard(Modifier.fillMaxWidth()) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(MaterialTheme.spacing.lg),
        ) {
            Avatar(name = user?.name.orEmpty(), size = 64.dp)
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xxs)) {
                Text(user?.name.orEmpty(), style = MaterialTheme.typography.titleLarge)
                Text(
                    user?.email.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrencyPicker(selected: String, enabled: Boolean, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val current = Currencies.find(selected)
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (enabled) expanded = it }) {
        OutlinedTextField(
            value = current?.let { "${it.code} · ${it.name} (${it.symbol})" } ?: selected,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text("Default currency") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Currencies.all.forEach { currency ->
                DropdownMenuItem(
                    text = { Text("${currency.code} · ${currency.name}") },
                    trailingIcon = { Text(currency.symbol, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    onClick = {
                        onSelect(currency.code)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun AboutCard(state: AccountState, onCheckServer: () -> Unit) {
    val (label, color) = when (state.serverStatus) {
        ServerStatus.Checking -> "Checking server…" to MaterialTheme.colorScheme.outline
        ServerStatus.Online -> "Server online" to MaterialTheme.extendedColors.positive
        ServerStatus.Offline -> "Server unreachable" to MaterialTheme.extendedColors.negative
    }
    AppCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(MaterialTheme.spacing.lg),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(color, CircleShape))
                Text(
                    label,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f).padding(start = MaterialTheme.spacing.md),
                )
                TertiaryButton("Check", onClick = onCheckServer, enabled = state.serverStatus != ServerStatus.Checking)
            }
            Text(
                state.versionLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
