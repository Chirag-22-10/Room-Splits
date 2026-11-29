package com.roomsplits.app.ui.screens.account

import com.roomsplits.app.PlatformInfo
import com.roomsplits.app.data.auth.InMemoryTokenStorage
import com.roomsplits.app.data.auth.SessionTokens
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.JvmSqlDriverFactory
import com.roomsplits.app.data.remote.AppConfig
import com.roomsplits.app.data.remote.AuthApi
import com.roomsplits.app.data.remote.HealthApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.AuthState
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.api.UpdateProfileRequest
import com.roomsplits.shared.model.User
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class AccountProfileTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val user = User("u1", "Asha Mehta", "asha@example.com", "INR", Instant.fromEpochSeconds(0))
    private val patches = mutableListOf<UpdateProfileRequest>()

    private suspend fun signedInViewModel(): Pair<AccountViewModel, AuthRepository> {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            when {
                request.url.encodedPath == "/auth/login" -> respond(
                    AppJson.encodeToString(
                        AuthResponse.serializer(),
                        AuthResponse(user, AuthTokens("a", "r", Instant.fromEpochSeconds(4_000_000_000))),
                    ),
                    HttpStatusCode.OK,
                    json,
                )

                request.method == HttpMethod.Patch -> {
                    val body = AppJson.decodeFromString(
                        UpdateProfileRequest.serializer(),
                        (request.body as TextContent).text,
                    )
                    patches += body
                    val updated = user.copy(
                        name = body.name ?: user.name,
                        defaultCurrency = body.defaultCurrency ?: user.defaultCurrency,
                    )
                    respond(AppJson.encodeToString(User.serializer(), updated), HttpStatusCode.OK, json)
                }

                else -> respond("{}", HttpStatusCode.OK, json)
            }
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", debug = false))
        val auth =
            AuthRepository(
                AuthApi(http),
                SessionTokens(InMemoryTokenStorage()),
                DatabaseProvider(JvmSqlDriverFactory(null)),
            )
        auth.login("asha@example.com", "splitwise1")
        return AccountViewModel(PlatformInfo("Test", "1.0"), HealthApi(http), auth) to auth
    }

    @Test
    fun formStartsFromTheProfileAndIsNotDirty() = runTest {
        val (vm, _) = signedInViewModel()
        val state = vm.state.value
        assertEquals("Asha Mehta", state.name)
        assertEquals("INR", state.currency)
        assertFalse(state.dirty)
    }

    @Test
    fun savingSendsOnlyChangedFieldsAndUpdatesTheSession() = runTest {
        val (vm, auth) = signedInViewModel()
        vm.onIntent(AccountIntent.CurrencyChanged("USD"))
        assertTrue(vm.state.value.dirty)

        vm.onIntent(AccountIntent.Save)

        assertEquals(AccountEffect.ShowMessage("Profile saved"), vm.effects.first())
        assertEquals(listOf(UpdateProfileRequest(name = null, defaultCurrency = "USD")), patches)
        assertEquals("USD", (auth.state.value as AuthState.SignedIn).user.defaultCurrency)
        assertFalse(vm.state.first { !it.saving }.dirty)
    }

    @Test
    fun blankNameIsRejectedOnTheFieldWithoutCallingTheServer() = runTest {
        val (vm, _) = signedInViewModel()
        vm.onIntent(AccountIntent.NameChanged("   "))
        vm.onIntent(AccountIntent.Save)

        assertEquals("Enter your name.", vm.state.first { !it.saving }.nameError)
        assertTrue(patches.isEmpty())
    }
}
