package com.roomsplits.app.data.auth

import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthTokens
import com.russhwolf.settings.Settings

/**
 * Tokens as JSON in a platform [Settings] store: the Keychain on iOS, localStorage on Web,
 * Java preferences on desktop. Android uses [TokenStorage] backed by the Keystore instead.
 */
class SettingsTokenStorage(private val settings: Settings) : TokenStorage {
    override suspend fun read(): AuthTokens? = settings.getStringOrNull(KEY)?.let { stored ->
        runCatching { AppJson.decodeFromString(AuthTokens.serializer(), stored) }
            .onFailure { settings.remove(KEY) }
            .getOrNull()
    }

    override suspend fun write(tokens: AuthTokens) {
        settings.putString(KEY, AppJson.encodeToString(AuthTokens.serializer(), tokens))
    }

    override suspend fun clear() {
        settings.remove(KEY)
    }

    private companion object {
        const val KEY = "auth.tokens"
    }
}
