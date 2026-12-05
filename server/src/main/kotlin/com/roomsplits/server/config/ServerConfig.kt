package com.roomsplits.server.config

import com.roomsplits.shared.AppInfo
import java.security.SecureRandom
import java.util.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

data class DatabaseConfig(val url: String, val user: String, val password: String, val maxPoolSize: Int = 10)

data class JwtConfig(
    val secret: String,
    val issuer: String = "room-splits",
    val audience: String = "room-splits-app",
    val accessTokenTtl: Duration = 15.minutes,
    val refreshTokenTtl: Duration = 60.days,
    /** True when no JWT_SECRET was configured and a throwaway one was generated. */
    val generated: Boolean = false,
)

data class ServerConfig(
    val port: Int,
    val database: DatabaseConfig,
    /** Hosts (with port) allowed to call the API from a browser, e.g. the Web dev server. */
    val corsHosts: List<String>,
    val jwt: JwtConfig,
    val authRequestsPerMinute: Int = 20,
    /** Where the Web app lives; invite links point here (`<appBaseUrl>/join/CODE`). */
    val appBaseUrl: String = "http://localhost:3000",
    val bcryptCost: Int = 12,
    /** Where receipt images are stored. */
    val receiptsDir: String = "data/receipts",
    /** Exchange-rate source; `{base}` is replaced with a currency code. Only codes are ever sent. */
    val ratesUrl: String = "https://open.er-api.com/v6/latest/{base}",
) {
    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()): ServerConfig = ServerConfig(
            port = env["PORT"]?.toInt() ?: AppInfo.SERVER_PORT,
            database = DatabaseConfig(
                url = env["DATABASE_URL"] ?: "jdbc:postgresql://localhost:5432/roomsplits",
                user = env["DATABASE_USER"] ?: "roomsplits",
                password = env["DATABASE_PASSWORD"] ?: "roomsplits",
                maxPoolSize = env["DATABASE_POOL_SIZE"]?.toInt() ?: 10,
            ),
            corsHosts = (env["CORS_ALLOWED_HOSTS"] ?: "localhost:3000,127.0.0.1:3000")
                .split(',').map(String::trim).filter(String::isNotEmpty),
            jwt = env["JWT_SECRET"]?.let { secret ->
                require(secret.length >= 32) { "JWT_SECRET must be at least 32 characters" }
                JwtConfig(secret)
            } ?: JwtConfig(secret = randomSecret(), generated = true),
            authRequestsPerMinute = env["AUTH_REQUESTS_PER_MINUTE"]?.toInt() ?: 20,
            appBaseUrl = (env["APP_BASE_URL"] ?: "http://localhost:3000").trimEnd('/'),
            receiptsDir = env["RECEIPTS_DIR"] ?: "data/receipts",
            ratesUrl = env["EXCHANGE_RATES_URL"] ?: "https://open.er-api.com/v6/latest/{base}",
        )

        fun randomSecret(): String = ByteArray(48).also(SecureRandom()::nextBytes)
            .let(Base64.getUrlEncoder().withoutPadding()::encodeToString)
    }
}
