package com.roomsplits.app.data.remote

import com.roomsplits.app.data.auth.SessionListener
import com.roomsplits.app.data.auth.SessionTokens
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.api.RefreshRequest
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.post
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.util.AttributeKey
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds

class SessionAuth(
    val tokens: SessionTokens,
    /** Lazy because the listener (auth repository) itself depends on the HTTP client. */
    val listener: Lazy<SessionListener>,
    val clock: Clock = Clock.System,
)

private val SkipAuth = AttributeKey<Unit>("SkipAuth")

/** Auth endpoints authenticate with credentials or refresh tokens, never with the access token. */
fun HttpRequestBuilder.skipAuth() = attributes.put(SkipAuth, Unit)

private val RefreshAhead = 30.seconds

/**
 * Adds `Authorization: Bearer` to every request, refreshes tokens shortly before they expire, and on a
 * 401 refreshes once and retries. Concurrent requests share a single refresh call.
 */
fun HttpClient.installBearerAuth(auth: SessionAuth) {
    val client = this
    val refreshLock = Mutex()

    suspend fun refresh(stale: AuthTokens): AuthTokens? = refreshLock.withLock {
        val current = auth.tokens.current() ?: return null
        if (current != stale) return current // Another request already refreshed.
        val result = apiCall {
            client.post("auth/refresh") {
                skipAuth()
                jsonBody(RefreshRequest(current.refreshToken))
            }.toResult<AuthResponse>()
        }
        when (result) {
            is AppResult.Success -> {
                auth.tokens.set(result.value.tokens)
                auth.listener.value.onSessionRefreshed(result.value.user)
                result.value.tokens
            }

            is AppResult.Failure -> {
                if (result.error is AppError.Unauthorized) auth.listener.value.onSessionExpired()
                null // Offline: keep the tokens and let the caller see the original response.
            }
        }
    }

    plugin(HttpSend).intercept { request ->
        if (request.attributes.contains(SkipAuth)) return@intercept execute(request)
        var tokens = auth.tokens.current() ?: return@intercept execute(request)
        if (tokens.accessTokenExpiresAt - auth.clock.now() < RefreshAhead) {
            tokens = refresh(tokens) ?: auth.tokens.current() ?: return@intercept execute(request)
        }

        request.headers[HttpHeaders.Authorization] = "Bearer ${tokens.accessToken}"
        val call = execute(request)
        if (call.response.status != HttpStatusCode.Unauthorized) return@intercept call

        val fresh = refresh(tokens) ?: return@intercept call
        request.headers[HttpHeaders.Authorization] = "Bearer ${fresh.accessToken}"
        execute(request)
    }
}
