package com.roomsplits.app.data.remote

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import platform.Foundation.NSBundle
import kotlin.experimental.ExperimentalNativeApi

actual fun platformHttpEngine(): HttpClientEngine = Darwin.create()

/** The API address comes from the RS_API_BASE_URL build setting (via Info.plist), so devices can reach a dev Mac. */
@OptIn(ExperimentalNativeApi::class)
fun iosAppConfig() = AppConfig(
    apiBaseUrl = (NSBundle.mainBundle.objectForInfoDictionaryKey("RSApiBaseUrl") as? String)
        ?.takeIf { it.isNotBlank() } ?: "http://localhost:8080",
    debug = Platform.isDebugBinary,
)
