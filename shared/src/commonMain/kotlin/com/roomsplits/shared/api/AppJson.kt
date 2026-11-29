package com.roomsplits.shared.api

import kotlinx.serialization.json.Json

/** One JSON configuration for clients and server so payloads always round-trip. */
val AppJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}
