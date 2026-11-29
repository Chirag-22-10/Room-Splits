package com.roomsplits.app.data.auth

import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.model.User
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** In-memory cache in front of [TokenStorage], so requests don't hit the Keychain/Keystore each time. */
class SessionTokens(private val storage: TokenStorage) {
    private val mutex = Mutex()
    private var loaded = false
    private var cached: AuthTokens? = null

    suspend fun current(): AuthTokens? = mutex.withLock {
        if (!loaded) {
            cached = storage.read()
            loaded = true
        }
        cached
    }

    suspend fun set(tokens: AuthTokens) = mutex.withLock {
        storage.write(tokens)
        cached = tokens
        loaded = true
    }

    suspend fun clear() = mutex.withLock {
        storage.clear()
        cached = null
        loaded = true
    }
}

/** Told about background token changes by the HTTP layer; implemented by the auth repository. */
interface SessionListener {
    suspend fun onSessionRefreshed(user: User)

    /** The refresh token was rejected: the user must sign in again. */
    suspend fun onSessionExpired()
}
