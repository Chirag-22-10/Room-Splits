package com.roomsplits.shared.validation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthValidationTest {
    @Test
    fun emailsAreNormalisedAndValidated() {
        assertEquals("asha@example.com", AuthValidation.normalizeEmail("  Asha@Example.COM "))
        assertNull(AuthValidation.emailError("o'neil+splits@mail.co.in"))
        assertNotNull(AuthValidation.emailError("asha@"))
        assertNotNull(AuthValidation.emailError("asha example.com"))
        assertNotNull(AuthValidation.emailError(""))
    }

    @Test
    fun passwordsNeedLengthLetterAndDigit() {
        assertNull(AuthValidation.passwordError("splitwise1"))
        assertEquals("Use at least 8 characters.", AuthValidation.passwordError("abc12"))
        assertNotNull(AuthValidation.passwordError("onlyletters"))
        assertNotNull(AuthValidation.passwordError("12345678"))
    }

    @Test
    fun namesCollapseWhitespace() {
        assertEquals("Asha Mehta", AuthValidation.normalizeName("  Asha   Mehta "))
        assertNotNull(AuthValidation.nameError("   "))
        assertNotNull(AuthValidation.nameError("x".repeat(61)))
    }

    @Test
    fun signupErrorsReportEveryField() {
        val errors = AuthValidation.signupErrors("", "bad", "short")
        assertEquals(setOf("name", "email", "password"), errors.keys)
        assertTrue(AuthValidation.signupErrors("Asha", "asha@example.com", "goodpass1").isEmpty())
    }

    @Test
    fun passwordStrengthGrowsWithLengthAndVariety() {
        assertEquals(0, AuthValidation.passwordStrength(""))
        assertEquals(1, AuthValidation.passwordStrength("abc"))
        assertEquals(2, AuthValidation.passwordStrength("splitwise1"))
        assertEquals(3, AuthValidation.passwordStrength("Split-Wise-2026"))
    }

    @Test
    fun profileUpdatesValidateOnlyPresentFields() {
        assertTrue(AuthValidation.profileErrors(null, null).isEmpty())
        assertTrue(AuthValidation.profileErrors("Asha", "usd").isEmpty())
        assertEquals(setOf("name", "defaultCurrency"), AuthValidation.profileErrors(" ", "XYZ").keys)
    }
}
