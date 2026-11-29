package com.roomsplits.server.auth

import at.favre.lib.crypto.bcrypt.BCrypt
import at.favre.lib.crypto.bcrypt.LongPasswordStrategies

/** bcrypt with SHA-512 pre-hashing, so passwords longer than bcrypt's 72-byte limit are fully used. */
class PasswordHasher(private val cost: Int) {
    private val version = BCrypt.Version.VERSION_2A
    private val longPasswords = LongPasswordStrategies.hashSha512(version)
    private val hasher = BCrypt.with(version, longPasswords)
    private val verifier = BCrypt.verifyer(version, longPasswords)

    /** Compared against when the user doesn't exist, so login takes the same time either way. */
    private val decoyHash by lazy { hash("decoy-password-for-timing") }

    fun hash(password: String): String = hasher.hashToString(cost, password.toCharArray())

    fun verify(password: String, hash: String?): Boolean {
        val result = verifier.verify(password.toCharArray(), hash ?: decoyHash)
        return hash != null && result.verified
    }
}
