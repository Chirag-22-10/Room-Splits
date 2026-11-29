package com.roomsplits.app.ui.screens.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.roomsplits.app.ui.components.AppTextField
import com.roomsplits.app.ui.components.ErrorBanner
import com.roomsplits.app.ui.components.PasswordField
import com.roomsplits.app.ui.components.PrimaryButton
import com.roomsplits.app.ui.components.TertiaryButton
import com.roomsplits.app.ui.mvi.CollectEffects
import com.roomsplits.app.ui.theme.spacing
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LoginScreen(
    onCreateAccount: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LoginViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    // Navigation follows the session state (see AppNavHost); here we only tidy up the keyboard.
    CollectEffects(viewModel.effects) { effect ->
        when (effect) {
            LoginEffect.LoggedIn -> keyboard?.hide()
        }
    }
    LoginContent(state, viewModel::onIntent, onCreateAccount, modifier)
}

@Composable
fun LoginContent(
    state: LoginState,
    onIntent: (LoginIntent) -> Unit,
    onCreateAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AuthLayout(
        title = "Welcome back",
        subtitle = "Log in to see who owes what.",
        modifier = modifier,
    ) {
        ErrorBanner(state.formError)
        AppTextField(
            value = state.email,
            onValueChange = { onIntent(LoginIntent.EmailChanged(it)) },
            label = "Email",
            leadingIcon = Icons.Outlined.Email,
            error = state.emailError,
            enabled = !state.submitting,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier.semantics { contentType = ContentType.EmailAddress + ContentType.Username },
        )
        PasswordField(
            value = state.password,
            onValueChange = { onIntent(LoginIntent.PasswordChanged(it)) },
            leadingIcon = Icons.Outlined.Lock,
            error = state.passwordError,
            imeAction = ImeAction.Done,
            keyboardActions = KeyboardActions(onDone = { onIntent(LoginIntent.Submit) }),
            modifier = Modifier.semantics { contentType = ContentType.Password },
        )
        PrimaryButton(
            text = "Log in",
            onClick = { onIntent(LoginIntent.Submit) },
            loading = state.submitting,
        )
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                "New to Room Splits?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TertiaryButton("Create an account", onClick = onCreateAccount, enabled = !state.submitting)
        }
    }
}
