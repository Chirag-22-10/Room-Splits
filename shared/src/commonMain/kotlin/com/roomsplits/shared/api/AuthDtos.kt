package com.roomsplits.shared.api

import com.roomsplits.shared.model.User
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class SignupRequest(val name: String, val email: String, val password: String)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class RefreshRequest(val refreshToken: String)

@Serializable
data class AuthTokens(val accessToken: String, val refreshToken: String, val accessTokenExpiresAt: Instant)

@Serializable
data class AuthResponse(val user: User, val tokens: AuthTokens)

/** Only the fields that are present are changed. */
@Serializable
data class UpdateProfileRequest(val name: String? = null, val defaultCurrency: String? = null)
