package com.roomsplits.app.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AvatarTest {
    @Test
    fun initialsUseFirstAndLastWord() {
        assertEquals("AS", initials("Asha Mehta Shah"))
        assertEquals("JO", initials("jo"))
        assertEquals("?", initials("   "))
    }

    @Test
    fun colourIndexIsStableAndCaseInsensitive() {
        val a = avatarColorIndex("Riya", 8)
        assertEquals(a, avatarColorIndex(" riya ", 8))
        assertTrue(a in 0 until 8)
    }
}
