package com.roomsplits.server

import com.roomsplits.server.config.DatabaseConfig
import com.roomsplits.server.config.JwtConfig
import com.roomsplits.server.config.ServerConfig
import com.roomsplits.server.rates.RateProvider
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.SignupRequest
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Fresh in-memory H2 (PostgreSQL mode) per test, migrated by Flyway exactly like production. */
fun testConfig(authRequestsPerMinute: Int = 100) = ServerConfig(
    port = 0,
    database = DatabaseConfig(
        url = "jdbc:h2:mem:${Uuid.random()};MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;" +
            "DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        user = "sa",
        password = "",
        maxPoolSize = 4,
    ),
    corsHosts = listOf("localhost:3000"),
    jwt = JwtConfig(secret = "test-secret-that-is-long-enough-for-hmac-256"),
    authRequestsPerMinute = authRequestsPerMinute,
    // Minimum bcrypt cost keeps tests fast; production uses 12.
    bcryptCost = 4,
    receiptsDir = java.nio.file.Files.createTempDirectory("receipts").toString(),
)

fun serverTest(
    config: ServerConfig = testConfig(),
    clock: Clock = Clock.System,
    // Tests never reach the real exchange-rate source.
    rateProvider: RateProvider = RateProvider { null },
    block: suspend ApplicationTestBuilder.(client: HttpClient) -> Unit,
) = testApplication {
    application { module(config, clock, rateProvider) }
    val client = createClient { install(ContentNegotiation) { json(AppJson) } }
    block(client)
}

fun HttpRequestBuilder.json(body: Any) {
    contentType(ContentType.Application.Json)
    setBody(body)
}

suspend fun HttpClient.signup(
    name: String = "Asha Mehta",
    email: String = "asha@example.com",
    password: String = "splitwise1",
): AuthResponse = post("/auth/signup") { json(SignupRequest(name, email, password)) }.body()

fun HttpRequestBuilder.auth(session: AuthResponse) = bearerAuth(session.tokens.accessToken)

/** A clock tests can move forward. */
class TestClock(var now: Instant = Clock.System.now()) : Clock {
    override fun now(): Instant = now

    fun advance(by: Duration) {
        now += by
    }
}
