package com.roomsplits.app.data.repository

import com.roomsplits.app.data.auth.InMemoryTokenStorage
import com.roomsplits.app.data.auth.SessionTokens
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.JvmSqlDriverFactory
import com.roomsplits.app.data.remote.AppConfig
import com.roomsplits.app.data.remote.AuthApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.model.User
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.KSerializer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class AuthRepositoryTest {
    private val user = User("u1", "Asha Mehta", "asha@example.com", "INR", Instant.fromEpochSeconds(0))
    private val tokens = AuthTokens("access", "refresh", Instant.fromEpochSeconds(900))
    private val requests = mutableListOf<String>()

    private fun repository(
        storage: InMemoryTokenStorage = InMemoryTokenStorage(),
        database: DatabaseProvider = DatabaseProvider(JvmSqlDriverFactory(file = null)),
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): AuthRepository {
        val engine = MockEngine { request ->
            requests += "${request.method.value} ${request.url.encodedPath}"
            handler(request)
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", debug = false))
        return AuthRepository(AuthApi(http), SessionTokens(storage), database)
    }

    private fun <T> MockRequestHandleScope.json(
        serializer: KSerializer<T>,
        value: T,
        status: HttpStatusCode = HttpStatusCode.OK,
    ) = respond(
        AppJson.encodeToString(serializer, value),
        status,
        headersOf(HttpHeaders.ContentType, "application/json"),
    )

    @Test
    fun loginStoresTokensAndSignsIn() = runTest {
        val storage = InMemoryTokenStorage()
        val repo = repository(storage) { json(AuthResponse.serializer(), AuthResponse(user, tokens)) }

        val result = repo.login(" Asha@Example.com ", "splitwise1")

        assertEquals(AppResult.Success(user), result)
        assertEquals(AuthState.SignedIn(user), repo.state.value)
        assertEquals(tokens, storage.read())
    }

    @Test
    fun invalidInputNeverReachesTheServer() = runTest {
        val repo = repository { error("should not be called") }

        val login = repo.login("not-an-email", "")
        val signup = repo.signup("", "a@b.co", "short")

        assertEquals(setOf("email", "password"), (login.failure() as AppError.Validation).fields.keys)
        assertEquals(setOf("name", "password"), (signup.failure() as AppError.Validation).fields.keys)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun wrongPasswordKeepsTheServerMessage() = runTest {
        val repo = repository {
            json(
                ApiErrorBody.serializer(),
                ApiErrorBody("unauthorized", "That email and password don't match."),
                HttpStatusCode.Unauthorized,
            )
        }
        val result = repo.login("asha@example.com", "wrongpass1")
        assertEquals(AppError.Unauthorized("That email and password don't match."), result.failure())
        assertEquals(AuthState.Restoring, repo.state.value)
    }

    @Test
    fun restoreSignsInFromCacheWithoutNetwork() = runTest {
        val storage = InMemoryTokenStorage()
        val database = DatabaseProvider(JvmSqlDriverFactory(file = null))
        repository(storage, database) { json(AuthResponse.serializer(), AuthResponse(user, tokens)) }
            .login("asha@example.com", "splitwise1")
        requests.clear()

        val relaunched = repository(storage, database) { error("offline") }
        relaunched.restore()

        assertEquals(AuthState.SignedIn(user), relaunched.state.value)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun restoreWithoutTokensIsSignedOut() = runTest {
        val repo = repository { error("offline") }
        repo.restore()
        assertIs<AuthState.SignedOut>(repo.state.value)
    }

    @Test
    fun logoutRevokesOnServerAndClearsEverythingEvenOffline() = runTest {
        val storage = InMemoryTokenStorage()
        val repo = repository(storage) { request ->
            if (request.url.encodedPath.endsWith("logout")) throw kotlinx.io.IOException("offline")
            json(AuthResponse.serializer(), AuthResponse(user, tokens))
        }
        repo.login("asha@example.com", "splitwise1")

        repo.logout()

        assertTrue("POST /auth/logout" in requests)
        assertNull(storage.read())
        assertEquals(AuthState.SignedOut, repo.state.value)
    }

    private fun <T> AppResult<T>.failure(): AppError = (this as AppResult.Failure).error
}
