package com.roomsplits.app.data.auth

import com.roomsplits.shared.api.AuthTokens

/** Where the signed-in user's tokens live between launches. */
interface TokenStorage {
    suspend fun read(): AuthTokens?

    suspend fun write(tokens: AuthTokens)

    suspend fun clear()
}

class InMemoryTokenStorage : TokenStorage {
    private var tokens: AuthTokens? = null

    override suspend fun read(): AuthTokens? = tokens

    override suspend fun write(tokens: AuthTokens) {
        this.tokens = tokens
    }

    override suspend fun clear() {
        tokens = null
    }
}
