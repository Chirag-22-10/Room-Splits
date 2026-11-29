package com.roomsplits.app.ui.screens.auth

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.roomsplits.app.data.auth.InMemoryTokenStorage
import com.roomsplits.app.data.auth.SessionTokens
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.JvmSqlDriverFactory
import com.roomsplits.app.data.remote.AppConfig
import com.roomsplits.app.data.remote.AuthApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.model.User
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class SignupTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(status: HttpStatusCode, body: String): SignupViewModel {
        val engine = MockEngine { respond(body, status, headersOf(HttpHeaders.ContentType, "application/json")) }
        val http = createHttpClient(engine, AppConfig("https://api.test", debug = false))
        val repo = AuthRepository(
            AuthApi(http),
            SessionTokens(InMemoryTokenStorage()),
            DatabaseProvider(JvmSqlDriverFactory(file = null)),
        )
        return SignupViewModel(repo)
    }

    private fun SignupViewModel.fill(name: String, email: String, password: String) {
        onIntent(SignupIntent.NameChanged(name))
        onIntent(SignupIntent.EmailChanged(email))
        onIntent(SignupIntent.PasswordChanged(password))
    }

    @Test
    fun successfulSignupSignsIn() = runTest {
        val user = User("u1", "Asha", "asha@example.com", "INR", Instant.fromEpochSeconds(0))
        val body = AppJson.encodeToString(
            AuthResponse.serializer(),
            AuthResponse(user, AuthTokens("a", "r", Instant.fromEpochSeconds(900))),
        )
        val vm = viewModel(HttpStatusCode.Created, body)
        vm.fill("Asha", "asha@example.com", "splitwise1")
        vm.onIntent(SignupIntent.Submit)
        assertEquals(SignupEffect.SignedUp, vm.effects.first())
    }

    @Test
    fun existingEmailIsShownOnTheEmailField() = runTest {
        val vm =
            viewModel(
                HttpStatusCode.Conflict,
                """{"code":"conflict","message":"An account with this email already exists."}""",
            )
        vm.fill("Asha", "asha@example.com", "splitwise1")
        vm.onIntent(SignupIntent.Submit)

        val state = vm.state.first { !it.submitting }
        assertEquals("An account with this email already exists.", state.emailError)
        assertNull(state.formError)
    }

    @Test
    fun everyInvalidFieldIsReportedAtOnce() = runTest {
        val vm = viewModel(HttpStatusCode.InternalServerError, "")
        vm.fill(" ", "nope", "short")
        vm.onIntent(SignupIntent.Submit)

        val state = vm.state.first { !it.submitting }
        assertEquals("Enter your name.", state.nameError)
        assertEquals("Enter a valid email, like name@example.com.", state.emailError)
        assertEquals("Use at least 8 characters.", state.passwordError)
    }

    @Test
    fun strengthMeterAppearsForValidPasswords() = runComposeUiTest {
        setContent {
            RoomSplitsTheme {
                SignupContent(SignupState(password = "Split-Wise-2026"), onIntent = {}, onBackToLogin = {})
            }
        }
        onNodeWithContentDescription("Strong password").assertExists()
        onNodeWithText("At least 8 characters, with a letter and a number.").assertExists()
    }
}
