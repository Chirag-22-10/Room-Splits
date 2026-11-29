package com.roomsplits.app.data.auth

import com.roomsplits.shared.api.AuthTokens
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class SettingsTokenStorageTest {
    private val tokens = AuthTokens("access", "refresh", Instant.fromEpochSeconds(1_700_000_000))

    @Test
    fun roundTripsAndClears() = runTest {
        val storage = SettingsTokenStorage(MapSettings())
        assertNull(storage.read())

        storage.write(tokens)
        assertEquals(tokens, storage.read())

        storage.clear()
        assertNull(storage.read())
    }

    @Test
    fun corruptValuesAreDiscarded() = runTest {
        val settings = MapSettings("auth.tokens" to "{not json")
        val storage = SettingsTokenStorage(settings)
        assertNull(storage.read())
        assertNull(settings.getStringOrNull("auth.tokens"))
    }
}
