package com.roomsplits.app.ui.screens.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class LoginContentTest {
    @Test
    fun typingAndSubmittingSendsIntents() = runComposeUiTest {
        val intents = mutableListOf<LoginIntent>()
        var createAccountClicked = false
        setContent {
            // Mirrors the view model's reducer so the fields behave like the real screen.
            var state by remember { mutableStateOf(LoginState()) }
            RoomSplitsTheme {
                LoginContent(
                    state = state,
                    onIntent = { intent ->
                        intents += intent
                        state = when (intent) {
                            is LoginIntent.EmailChanged -> state.copy(email = intent.value)
                            is LoginIntent.PasswordChanged -> state.copy(password = intent.value)
                            LoginIntent.Submit -> state
                        }
                    },
                    onCreateAccount = { createAccountClicked = true },
                )
            }
        }

        onNodeWithText("Email").performTextInput("asha@example.com")
        onNodeWithText("Password").performTextInput("splitwise1")
        onNodeWithText("Log in").performClick()
        onNodeWithText("Create an account").performClick()

        assertEquals(
            listOf(
                LoginIntent.EmailChanged("asha@example.com"),
                LoginIntent.PasswordChanged("splitwise1"),
                LoginIntent.Submit,
            ),
            intents,
        )
        assertTrue(createAccountClicked)
    }

    @Test
    fun showsFieldAndFormErrors() = runComposeUiTest {
        setContent {
            RoomSplitsTheme {
                LoginContent(
                    LoginState(emailError = "Enter a valid email", formError = "You're offline"),
                    onIntent = {},
                    onCreateAccount = {},
                )
            }
        }
        onNodeWithText("Enter a valid email").assertExists()
        onNodeWithText("You're offline").assertExists()
    }

    @Test
    fun submittingDisablesTheForm() = runComposeUiTest {
        setContent {
            RoomSplitsTheme {
                LoginContent(LoginState(submitting = true), onIntent = {}, onCreateAccount = {})
            }
        }
        onNodeWithText("Create an account").assertIsNotEnabled()
    }
}
