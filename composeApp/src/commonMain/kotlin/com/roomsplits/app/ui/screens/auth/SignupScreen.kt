package com.roomsplits.app.ui.screens.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.components.AppTextField
import com.roomsplits.app.ui.components.ErrorBanner
import com.roomsplits.app.ui.components.PasswordField
import com.roomsplits.app.ui.components.PrimaryButton
import com.roomsplits.app.ui.components.TertiaryButton
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.extendedColors
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.validation.AuthValidation
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SignupScreen(
    onBackToLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SignupViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            SignupEffect.SignedUp -> keyboard?.hide()
        }
    }
    SignupContent(state, viewModel::onIntent, onBackToLogin, modifier)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignupContent(
    state: SignupState,
    onIntent: (SignupIntent) -> Unit,
    onBackToLogin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AuthLayout(
        title = "Create your account",
        subtitle = "Track shared bills with roommates, trips and friends.",
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBackToLogin) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back to log in")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) {
        ErrorBanner(state.formError)
        AppTextField(
            value = state.name,
            onValueChange = { onIntent(SignupIntent.NameChanged(it)) },
            label = "Your name",
            leadingIcon = Icons.Outlined.Person,
            error = state.nameError,
            enabled = !state.submitting,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.semantics { contentType = ContentType.PersonFullName },
        )
        AppTextField(
            value = state.email,
            onValueChange = { onIntent(SignupIntent.EmailChanged(it)) },
            label = "Email",
            leadingIcon = Icons.Outlined.Email,
            error = state.emailError,
            enabled = !state.submitting,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier.semantics { contentType = ContentType.EmailAddress + ContentType.Username },
        )
        Column {
            PasswordField(
                value = state.password,
                onValueChange = { onIntent(SignupIntent.PasswordChanged(it)) },
                leadingIcon = Icons.Outlined.Lock,
                error = state.passwordError,
                supportingText = "At least ${AuthValidation.PASSWORD_MIN} characters, with a letter and a number.",
                imeAction = ImeAction.Done,
                keyboardActions = KeyboardActions(onDone = { onIntent(SignupIntent.Submit) }),
                modifier = Modifier.semantics { contentType = ContentType.NewPassword },
            )
            AnimatedVisibility(visible = state.password.isNotEmpty() && state.passwordError == null) {
                PasswordStrengthMeter(state.passwordStrength, Modifier.padding(top = MaterialTheme.spacing.xs))
            }
        }
        PrimaryButton(
            text = "Create account",
            onClick = { onIntent(SignupIntent.Submit) },
            loading = state.submitting,
        )
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                "Already have an account?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TertiaryButton("Log in", onClick = onBackToLogin, enabled = !state.submitting)
        }
    }
}

@Composable
private fun PasswordStrengthMeter(strength: Int, modifier: Modifier = Modifier) {
    val (label, color) = when (strength) {
        3 -> "Strong password" to MaterialTheme.extendedColors.positive
        2 -> "Good password" to MaterialTheme.colorScheme.primary
        else -> "Weak password" to MaterialTheme.extendedColors.negative
    }
    val barColor by animateColorAsState(color, label = "strength-color")
    Row(
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = label },
    ) {
        repeat(3) { index ->
            Box(
                Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .background(if (index < strength) barColor else MaterialTheme.colorScheme.surfaceContainerHighest),
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = barColor,
            modifier = Modifier.padding(start = MaterialTheme.spacing.sm),
        )
    }
}
