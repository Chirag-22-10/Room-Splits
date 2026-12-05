package com.roomsplits.shared.validation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InviteCodesTest {
    @Test
    fun normalisesHumanInput() {
        assertEquals("K7QF2M9X", InviteCodes.normalize(" k7qf-2m9x "))
        assertNull(InviteCodes.normalize("K7QF2M9"), "too short")
        assertNull(InviteCodes.normalize("K7QF2M0X"), "0 is not in the alphabet")
        assertEquals("K7QF-2M9X", InviteCodes.format("K7QF2M9X"))
    }

    @Test
    fun extractsCodesFromLinks() {
        assertEquals("K7QF2M9X", InviteCodes.fromText("https://roomsplits.app/join/K7QF-2M9X"))
        assertEquals("K7QF2M9X", InviteCodes.fromText("roomsplits://join/k7qf2m9x?ref=share"))
        assertEquals("K7QF2M9X", InviteCodes.fromText("K7QF-2M9X"))
        assertNull(InviteCodes.fromText("https://roomsplits.app/groups/123"))
    }
}
