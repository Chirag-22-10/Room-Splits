package com.roomsplits.app.platform

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeepLinksTest {
    @AfterTest
    fun tearDown() = DeepLinks.consumeJoinCode()

    @Test
    fun recognisesJoinLinks() {
        assertTrue(DeepLinks.handle("roomsplits://join/K7QF-2M9X"))
        assertEquals("K7QF2M9X", DeepLinks.pendingJoinCode.value)
        assertTrue(DeepLinks.handle("https://roomsplits.app/join/abcd2345?utm=x"))
        assertEquals("ABCD2345", DeepLinks.pendingJoinCode.value)
    }

    @Test
    fun ignoresOtherLinks() {
        assertFalse(DeepLinks.handle("https://roomsplits.app/groups/K7QF2M9X"))
        assertFalse(DeepLinks.handle("https://roomsplits.app/join/nope"))
        assertNull(DeepLinks.pendingJoinCode.value)
    }
}
