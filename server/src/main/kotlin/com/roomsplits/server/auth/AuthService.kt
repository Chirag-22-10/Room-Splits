package com.roomsplits.server.auth

import com.roomsplits.server.plugins.ConflictException
import com.roomsplits.server.plugins.UnauthorizedException
import com.roomsplits.server.plugins.ValidationException
import com.roomsplits.server.users.UserRepository
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.LoginRequest
import com.roomsplits.shared.api.RefreshRequest
import com.roomsplits.shared.api.SignupRequest
import com.roomsplits.shared.validation.AuthValidation
import kotlin.uuid.Uuid

class AuthService(
    private val users: UserRepository,
    private val tokens: TokenService,
    private val hasher: PasswordHasher,
) {
    suspend fun signup(request: SignupRequest): AuthResponse {
        val errors = AuthValidation.signupErrors(request.name, request.email, request.password)
        if (errors.isNotEmpty()) throw ValidationException("Please fix the highlighted fields.", errors)

        val email = AuthValidation.normalizeEmail(request.email)
        val user = users.create(
            name = AuthValidation.normalizeName(request.name),
            email = email,
            passwordHash = hasher.hash(request.password),
            currency = DEFAULT_CURRENCY,
        ) ?: throw ConflictException("An account with this email already exists. Try logging in.")
        return AuthResponse(user, tokens.issue(Uuid.parse(user.id)))
    }

    suspend fun login(request: LoginRequest): AuthResponse {
        val record = users.findByEmail(AuthValidation.normalizeEmail(request.email))
        // Always run bcrypt so response time doesn't reveal whether the email is registered.
        if (!hasher.verify(request.password, record?.passwordHash) || record == null) {
            throw UnauthorizedException("That email and password don't match. Try again.")
        }
        return AuthResponse(record.user, tokens.issue(Uuid.parse(record.user.id)))
    }

    suspend fun refresh(request: RefreshRequest): AuthResponse {
        val (userId, newTokens) = tokens.rotate(request.refreshToken)
        val user = users.findById(userId)?.user ?: throw UnauthorizedException()
        return AuthResponse(user, newTokens)
    }

    suspend fun logout(request: RefreshRequest) = tokens.revoke(request.refreshToken)

    private companion object {
        const val DEFAULT_CURRENCY = "INR"
    }
}
