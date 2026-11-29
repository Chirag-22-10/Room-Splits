package com.roomsplits.app.ui.screens.auth

import com.roomsplits.app.data.auth.InMemoryTokenStorage
import com.roomsplits.app.data.auth.SessionTokens
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.JvmSqlDriverFactory
import com.roomsplits.app.data.remote.AppConfig
import com.roomsplits.app.data.remote.AuthApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.AuthRepository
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

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(status: HttpStatusCode, body: String): LoginViewModel {
        val engine = MockEngine { respond(body, status, headersOf(HttpHeaders.ContentType, "application/json")) }
        val http = createHttpClient(engine, AppConfig("https://api.test", debug = false))
        val repo = AuthRepository(
            AuthApi(http),
            SessionTokens(InMemoryTokenStorage()),
            DatabaseProvider(JvmSqlDriverFactory(file = null)),
        )
        return LoginViewModel(repo)
    }

    private suspend fun LoginViewModel.settled() = state.first { !it.submitting }

    @Test
    fun successfulLoginEmitsLoggedIn() = runTest {
        val user = User("u1", "Asha", "asha@example.com", "INR", Instant.fromEpochSeconds(0))
        val response = AuthResponse(user, AuthTokens("a", "r", Instant.fromEpochSeconds(900)))
        val vm = viewModel(HttpStatusCode.OK, AppJson.encodeToString(AuthResponse.serializer(), response))

        vm.onIntent(LoginIntent.EmailChanged("asha@example.com"))
        vm.onIntent(LoginIntent.PasswordChanged("splitwise1"))
        vm.onIntent(LoginIntent.Submit)

        assertEquals(LoginEffect.LoggedIn, vm.effects.first())
        assertNull(vm.settled().formError)
    }

    @Test
    fun invalidEmailShowsFieldErrorWithoutCallingServer() = runTest {
        val vm = viewModel(HttpStatusCode.InternalServerError, "")
        vm.onIntent(LoginIntent.EmailChanged("asha"))
        vm.onIntent(LoginIntent.PasswordChanged("x"))
        vm.onIntent(LoginIntent.Submit)

        val state = vm.settled()
        assertEquals("Enter a valid email, like name@example.com.", state.emailError)
        assertNull(state.formError)

        vm.onIntent(LoginIntent.EmailChanged("asha@"))
        assertNull(vm.state.value.emailError, "Editing a field clears its error")
    }

    @Test
    fun wrongPasswordShowsServerMessage() = runTest {
        val vm =
            viewModel(
                HttpStatusCode.Unauthorized,
                """{"code":"unauthorized","message":"That email and password don't match."}""",
            )
        vm.onIntent(LoginIntent.EmailChanged("asha@example.com"))
        vm.onIntent(LoginIntent.PasswordChanged("wrongpass1"))
        vm.onIntent(LoginIntent.Submit)

        assertEquals("That email and password don't match.", vm.settled().formError)
    }
}
