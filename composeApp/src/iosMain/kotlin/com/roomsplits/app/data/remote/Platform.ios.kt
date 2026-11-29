package com.roomsplits.app.data.remote

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import kotlin.experimental.ExperimentalNativeApi

actual fun platformHttpEngine(): HttpClientEngine = Darwin.create()

@OptIn(ExperimentalNativeApi::class)
fun iosAppConfig() = AppConfig(
    apiBaseUrl = "http://localhost:8080",
    debug = Platform.isDebugBinary,
)
