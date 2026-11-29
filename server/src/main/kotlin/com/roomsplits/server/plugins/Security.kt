package com.roomsplits.server.plugins

import com.roomsplits.server.auth.TokenService
import com.roomsplits.server.config.ServerConfig
import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.ApiErrorCode
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.response.respond
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

const val AUTH_JWT = "auth-jwt"
val AuthRateLimit = RateLimitName("auth")

data class UserPrincipal(val userId: Uuid)

fun ApplicationCall.userId(): Uuid = principal<UserPrincipal>()?.userId ?: throw UnauthorizedException()

fun Application.configureSecurity(config: ServerConfig, tokens: TokenService) {
    install(Authentication) {
        jwt(AUTH_JWT) {
            realm = "room-splits"
            verifier(tokens.verifier)
            validate { credential ->
                credential.payload.subject
                    ?.let { runCatching { Uuid.parse(it) }.getOrNull() }
                    ?.let(::UserPrincipal)
            }
            challenge { _, _ ->
                call.respond(
                    HttpStatusCode.Unauthorized,
                    ApiErrorBody(ApiErrorCode.UNAUTHORIZED, "Your session has expired. Please log in again."),
                )
            }
        }
    }
    install(RateLimit) {
        register(AuthRateLimit) {
            rateLimiter(limit = config.authRequestsPerMinute, refillPeriod = 1.minutes)
            requestKey { call -> call.request.origin.remoteAddress }
        }
    }
}
