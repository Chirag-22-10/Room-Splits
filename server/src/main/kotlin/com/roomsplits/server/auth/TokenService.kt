package com.roomsplits.server.auth

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import com.roomsplits.server.config.JwtConfig
import com.roomsplits.server.db.AppDatabase
import com.roomsplits.server.db.RefreshTokensTable
import com.roomsplits.server.db.fromDb
import com.roomsplits.server.db.toDb
import com.roomsplits.server.plugins.UnauthorizedException
import com.roomsplits.shared.api.AuthTokens
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlin.time.Clock
import kotlin.time.toJavaInstant
import kotlin.uuid.Uuid

/**
 * Short-lived JWT access tokens plus long-lived, single-use refresh tokens.
 * Presenting an already-used refresh token means it leaked, so every session of that user is revoked.
 */
class TokenService(private val db: AppDatabase, private val config: JwtConfig, private val clock: Clock) {
    private val algorithm = Algorithm.HMAC256(config.secret)
    private val random = SecureRandom()

    val verifier: JWTVerifier = JWT.require(algorithm)
        .withIssuer(config.issuer)
        .withAudience(config.audience)
        .build()

    suspend fun issue(userId: Uuid): AuthTokens = db.query { issueIn(this, userId) }

    /** Consumes [refreshToken] and returns the owner plus a fresh token pair. */
    suspend fun rotate(refreshToken: String): Pair<Uuid, AuthTokens> = db.query {
        val row = RefreshTokensTable.selectAll()
            .where { RefreshTokensTable.tokenHash eq hash(refreshToken) }
            .forUpdate()
            .singleOrNull() ?: throw UnauthorizedException(SESSION_EXPIRED)
        val userId = row[RefreshTokensTable.userId]
        val now = clock.now()
        when {
            row[RefreshTokensTable.revokedAt] != null -> {
                revokeAllIn(userId)
                commit()
                throw UnauthorizedException(SESSION_EXPIRED)
            }

            row[RefreshTokensTable.expiresAt].fromDb() <= now -> throw UnauthorizedException(SESSION_EXPIRED)
        }
        RefreshTokensTable.update({ RefreshTokensTable.id eq row[RefreshTokensTable.id] }) {
            it[revokedAt] = now.toDb()
        }
        userId to issueIn(this, userId)
    }

    suspend fun revoke(refreshToken: String) = db.query {
        RefreshTokensTable.update({
            (RefreshTokensTable.tokenHash eq hash(refreshToken)) and RefreshTokensTable.revokedAt.isNull()
        }) { it[revokedAt] = clock.now().toDb() }
    }

    private fun issueIn(tx: JdbcTransaction, userId: Uuid): AuthTokens = with(tx) {
        val now = clock.now()
        val accessExpiresAt = now + config.accessTokenTtl
        val accessToken = JWT.create()
            .withIssuer(config.issuer)
            .withAudience(config.audience)
            .withSubject(userId.toString())
            .withIssuedAt(now.toJavaInstant())
            .withExpiresAt(accessExpiresAt.toJavaInstant())
            .sign(algorithm)
        val refreshToken = ByteArray(32).also(random::nextBytes)
            .let(Base64.getUrlEncoder().withoutPadding()::encodeToString)
        RefreshTokensTable.insert {
            it[id] = Uuid.random()
            it[RefreshTokensTable.userId] = userId
            it[tokenHash] = hash(refreshToken)
            it[createdAt] = now.toDb()
            it[expiresAt] = (now + config.refreshTokenTtl).toDb()
        }
        AuthTokens(accessToken, refreshToken, accessExpiresAt)
    }

    private fun revokeAllIn(userId: Uuid) {
        RefreshTokensTable.update({
            (RefreshTokensTable.userId eq userId) and RefreshTokensTable.revokedAt.isNull()
        }) { it[revokedAt] = clock.now().toDb() }
    }

    private fun hash(token: String): String = MessageDigest.getInstance("SHA-256")
        .digest(token.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private companion object {
        const val SESSION_EXPIRED = "Your session has expired. Please log in again."
    }
}
