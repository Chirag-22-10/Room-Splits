package com.roomsplits.app.data.repository

import com.roomsplits.app.data.auth.SessionListener
import com.roomsplits.app.data.auth.SessionTokens
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.clearAll
import com.roomsplits.app.data.db.readMeta
import com.roomsplits.app.data.db.writeMeta
import com.roomsplits.app.data.remote.AuthApi
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.LoginRequest
import com.roomsplits.shared.api.RefreshRequest
import com.roomsplits.shared.api.SignupRequest
import com.roomsplits.shared.api.UpdateProfileRequest
import com.roomsplits.shared.model.User
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import com.roomsplits.shared.result.map
import com.roomsplits.shared.result.onSuccess
import com.roomsplits.shared.validation.AuthValidation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface AuthState {
    /** Stored session not read yet: show a splash, not the login screen. */
    data object Restoring : AuthState

    data object SignedOut : AuthState

    data class SignedIn(val user: User) : AuthState
}

class AuthRepository(
    private val api: AuthApi,
    private val tokens: SessionTokens,
    private val database: DatabaseProvider,
) : SessionListener {
    private val _state = MutableStateFlow<AuthState>(AuthState.Restoring)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    val currentUser: User? get() = (state.value as? AuthState.SignedIn)?.user

    /** Signs in from local storage only, so the app opens instantly and offline. */
    suspend fun restore() {
        val user = if (tokens.current() != null) database.readMeta(CURRENT_USER, User.serializer()) else null
        _state.value = if (user != null) AuthState.SignedIn(user) else AuthState.SignedOut
    }

    suspend fun login(email: String, password: String): AppResult<User> {
        val fields = buildMap {
            AuthValidation.emailError(email)?.let { put("email", it) }
            if (password.isEmpty()) put("password", "Enter your password.")
        }
        if (fields.isNotEmpty()) {
            return AppResult.Failure(
                AppError.Validation("Please fix the highlighted fields.", fields),
            )
        }
        return api.login(LoginRequest(AuthValidation.normalizeEmail(email), password)).map { startSession(it) }
    }

    suspend fun signup(name: String, email: String, password: String): AppResult<User> {
        val fields = AuthValidation.signupErrors(name, email, password)
        if (fields.isNotEmpty()) {
            return AppResult.Failure(
                AppError.Validation("Please fix the highlighted fields.", fields),
            )
        }
        val request = SignupRequest(
            name = AuthValidation.normalizeName(name),
            email = AuthValidation.normalizeEmail(email),
            password = password,
        )
        return api.signup(request).map { startSession(it) }
    }

    /** Re-reads the profile from the server; keeps the cached one when offline. */
    suspend fun refreshProfile(): AppResult<User> = api.me().onSuccess { updateUser(it) }

    /** Pass only what changed; validated locally first, then saved on the server. */
    suspend fun updateProfile(name: String? = null, defaultCurrency: String? = null): AppResult<User> {
        val fields = AuthValidation.profileErrors(name, defaultCurrency)
        if (fields.isNotEmpty()) {
            return AppResult.Failure(
                AppError.Validation("Please fix the highlighted fields.", fields),
            )
        }
        val request = UpdateProfileRequest(name?.let(AuthValidation::normalizeName), defaultCurrency?.uppercase())
        return api.updateProfile(request).onSuccess { updateUser(it) }
    }

    suspend fun logout() {
        // Best effort: the session ends locally even if the server can't be reached.
        tokens.current()?.let { api.logout(RefreshRequest(it.refreshToken)) }
        endSession()
    }

    override suspend fun onSessionRefreshed(user: User) = updateUser(user)

    override suspend fun onSessionExpired() = endSession()

    /** Drops every trace of the session, e.g. when the refresh token is rejected. */
    suspend fun endSession() {
        tokens.clear()
        database.clearAll()
        _state.value = AuthState.SignedOut
    }

    suspend fun updateUser(user: User) {
        database.writeMeta(CURRENT_USER, User.serializer(), user)
        if (_state.value is AuthState.SignedIn) _state.value = AuthState.SignedIn(user)
    }

    private suspend fun startSession(response: AuthResponse): User {
        tokens.set(response.tokens)
        database.writeMeta(CURRENT_USER, User.serializer(), response.user)
        _state.value = AuthState.SignedIn(response.user)
        return response.user
    }

    private companion object {
        const val CURRENT_USER = "session.user"
    }
}
