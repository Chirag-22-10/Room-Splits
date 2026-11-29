package com.roomsplits.app.data.remote

import com.roomsplits.shared.api.AppJson
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.logging.SIMPLE
import io.ktor.client.request.accept
import io.ktor.http.ContentType
import io.ktor.serialization.kotlinx.json.json

data class AppConfig(val apiBaseUrl: String, val debug: Boolean)

expect fun platformHttpEngine(): HttpClientEngine

fun createHttpClient(
    engine: HttpClientEngine,
    config: AppConfig,
    session: SessionAuth? = null,
    configure: HttpClientConfig<*>.() -> Unit = {},
): HttpClient = HttpClient(engine) {
    expectSuccess = false
    install(ContentNegotiation) { json(AppJson) }
    install(HttpTimeout) {
        connectTimeoutMillis = 10_000
        requestTimeoutMillis = 30_000
    }
    if (config.debug) {
        // INFO logs method, URL and status only: bodies and headers can carry tokens.
        install(Logging) {
            logger = Logger.SIMPLE
            level = LogLevel.INFO
        }
    }
    defaultRequest {
        url(config.apiBaseUrl.trimEnd('/') + "/")
        accept(ContentType.Application.Json)
    }
    configure()
}.also { client -> session?.let(client::installBearerAuth) }
