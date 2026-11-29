package com.roomsplits.app.data.remote

import com.roomsplits.app.data.auth.InMemoryTokenStorage
import com.roomsplits.app.data.auth.SessionListener
import com.roomsplits.app.data.auth.SessionTokens
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.api.LoginRequest
import com.roomsplits.shared.model.User
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class BearerAuthTest {
    private val now = Instant.fromEpochSeconds(1_800_000_000)
    private val clock = object : Clock {
        override fun now() = now
    }
    private val user = User("u1", "Asha", "asha@example.com", "INR", now)
    private val stale = AuthTokens("access-1", "refresh-1", now + 10.minutes)
    private val fresh = AuthTokens("access-2", "refresh-2", now + 15.minutes)

    private class RecordingListener : SessionListener {
        var refreshedUser: User? = null
        var expired = false

        override suspend fun onSessionRefreshed(user: User) {
            refreshedUser = user
        }

        override suspend fun onSessionExpired() {
            expired = true
        }
    }

    private class Server(val validToken: String) {
        val seen = mutableListOf<String>()
        var refreshCalls = 0
    }

    private suspend fun setUp(
        initial: AuthTokens? = stale,
        server: Server = Server(validToken = "access-2"),
        refreshOutcome: (Server) -> Pair<HttpStatusCode, String>,
    ): Triple<HttpClient, SessionTokens, RecordingListener> {
        val tokens = SessionTokens(InMemoryTokenStorage()).also { s -> initial?.let { s.set(it) } }
        val listener = RecordingListener()
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val bearer = request.headers[HttpHeaders.Authorization]
            server.seen += "$path ${bearer ?: "-"}"
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when (path) {
                "/auth/refresh" -> {
                    server.refreshCalls++
                    val (status, body) = refreshOutcome(server)
                    respond(body, status, json)
                }

                "/auth/login" -> respond("{}", HttpStatusCode.OK, json)

                else -> if (bearer == "Bearer ${server.validToken}") {
                    respond("{}", HttpStatusCode.OK, json)
                } else {
                    respond("""{"code":"unauthorized","message":"expired"}""", HttpStatusCode.Unauthorized, json)
                }
            }
        }
        val client = createHttpClient(
            engine,
            AppConfig("https://api.test", debug = false),
            SessionAuth(tokens, lazyOf(listener), clock),
        )
        return Triple(client, tokens, listener)
    }

    private val refreshOk: (Server) -> Pair<HttpStatusCode, String> = {
        HttpStatusCode.OK to AppJson.encodeToString(AuthResponse.serializer(), AuthResponse(user, fresh))
    }

    @Test
    fun attachesTheAccessTokenExceptOnAuthEndpoints() = runTest {
        val server = Server("access-2")
        val (client, _, _) = setUp(initial = fresh, server = server, refreshOutcome = refreshOk)
        client.get("groups")
        client.post("auth/login") {
            skipAuth()
            jsonBody(LoginRequest("a@b.co", "x"))
        }
        assertEquals(listOf("/groups Bearer access-2", "/auth/login -"), server.seen)
    }

    @Test
    fun refreshesOnceAndRetriesAfter401() = runTest {
        val server = Server("access-2")
        val (client, tokens, listener) = setUp(server = server, refreshOutcome = refreshOk)

        val response = client.get("groups")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(1, server.refreshCalls)
        assertEquals(fresh, tokens.current())
        assertEquals(user, listener.refreshedUser)
        assertEquals("/groups Bearer access-2", server.seen.last())
    }

    @Test
    fun concurrentFailuresShareOneRefresh() = runTest {
        val server = Server("access-2")
        val (client, _, _) = setUp(server = server, refreshOutcome = refreshOk)

        val statuses = List(5) { async { client.get("groups/$it").status } }.awaitAll()

        assertTrue(statuses.all { it == HttpStatusCode.OK })
        assertEquals(1, server.refreshCalls)
    }

    @Test
    fun rejectedRefreshEndsTheSession() = runTest {
        val server = Server("access-2")
        val (client, tokens, listener) = setUp(server = server) {
            HttpStatusCode.Unauthorized to """{"code":"unauthorized","message":"Session expired"}"""
        }

        val response = client.get("groups")

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertTrue(listener.expired)
        assertEquals(stale, tokens.current(), "Clearing tokens is the listener's job (AuthRepository.endSession)")
    }

    @Test
    fun offlineRefreshKeepsTokens() = runTest {
        val server = Server("access-2")
        val (client, tokens, listener) = setUp(server = server) { throw IOException("offline") }

        val response = client.get("groups")

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals(false, listener.expired)
        assertEquals(stale, tokens.current())
    }

    @Test
    fun refreshesAheadOfExpiry() = runTest {
        val server = Server("access-2")
        val nearlyExpired = stale.copy(accessTokenExpiresAt = now + 5.minutes / 20)
        val (client, _, _) = setUp(initial = nearlyExpired, server = server, refreshOutcome = refreshOk)

        client.get("groups")

        assertEquals(listOf("/auth/refresh -", "/groups Bearer access-2"), server.seen)
    }

    @Test
    fun signedOutRequestsGoWithoutAuthorization() = runTest {
        val server = Server("access-2")
        val (client, _, _) = setUp(initial = null, server = server, refreshOutcome = refreshOk)
        client.get("health")
        assertEquals(listOf("/health -"), server.seen)
    }
}
