package com.roomsplits.app.data.remote

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

actual fun platformHttpEngine(): HttpClientEngine = OkHttp.create()

fun jvmAppConfig() = AppConfig(
    apiBaseUrl = System.getProperty("roomsplits.api") ?: "http://localhost:8080",
    debug = true,
)
