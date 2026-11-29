package com.roomsplits.app.data.remote

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.js.Js
import kotlinx.browser.window

actual fun platformHttpEngine(): HttpClientEngine = Js.create()

/** The webpack dev server runs on :3000 and talks to the API on :8080; in production the API serves the app. */
fun webAppConfig(): AppConfig {
    val location = window.location
    val isDevServer = location.port == "3000"
    return AppConfig(
        apiBaseUrl = if (isDevServer) "${location.protocol}//${location.hostname}:8080" else location.origin,
        debug = location.hostname == "localhost" || location.hostname == "127.0.0.1",
    )
}
