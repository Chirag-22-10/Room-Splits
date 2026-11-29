package com.roomsplits.shared.validation

/**
 * Input rules shared by the server (authoritative) and the client forms (instant feedback).
 * Each function returns a user-facing problem, or null when the value is fine.
 */
object AuthValidation {
    const val NAME_MAX = 60
    const val PASSWORD_MIN = 8
    const val PASSWORD_MAX = 128
    private const val EMAIL_MAX = 254

    private val emailPattern = Regex("^[A-Za-z0-9._%+'-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}$")

    fun normalizeEmail(email: String): String = email.trim().lowercase()

    fun normalizeName(name: String): String = name.trim().replace(Regex("\\s+"), " ")

    fun nameError(name: String): String? {
        val value = normalizeName(name)
        return when {
            value.isEmpty() -> "Enter your name."
            value.length > NAME_MAX -> "Keep your name under $NAME_MAX characters."
            else -> null
        }
    }

    fun emailError(email: String): String? {
        val value = normalizeEmail(email)
        return when {
            value.isEmpty() -> "Enter your email."
            value.length > EMAIL_MAX || !emailPattern.matches(value) -> "Enter a valid email, like name@example.com."
            else -> null
        }
    }

    fun passwordError(password: String): String? = when {
        password.isEmpty() -> "Enter a password."
        password.length < PASSWORD_MIN -> "Use at least $PASSWORD_MIN characters."
        password.length > PASSWORD_MAX -> "Use at most $PASSWORD_MAX characters."
        password.none(Char::isLetter) || password.none(Char::isDigit) -> "Use at least one letter and one number."
        else -> null
    }

    fun signupErrors(name: String, email: String, password: String): Map<String, String> = buildMap {
        nameError(name)?.let { put("name", it) }
        emailError(email)?.let { put("email", it) }
        passwordError(password)?.let { put("password", it) }
    }
}
