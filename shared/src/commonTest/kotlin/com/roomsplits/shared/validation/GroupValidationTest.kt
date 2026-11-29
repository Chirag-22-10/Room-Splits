package com.roomsplits.shared.validation

import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.model.GroupType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GroupValidationTest {
    @Test
    fun groupsNeedANameAndKnownCurrency() {
        assertTrue(GroupValidation.createErrors(CreateGroupRequest("id", "Flat", GroupType.HOME, "INR")).isEmpty())
        assertEquals(
            setOf("name", "currency"),
            GroupValidation.createErrors(CreateGroupRequest("id", "  ", GroupType.HOME, "ZZZ")).keys,
        )
    }

    @Test
    fun membersNeedANameOrAValidEmail() {
        assertEquals(setOf("name"), GroupValidation.addMemberErrors(AddMemberRequest()).keys)
        assertTrue(GroupValidation.addMemberErrors(AddMemberRequest(name = "Priya")).isEmpty())
        assertTrue(GroupValidation.addMemberErrors(AddMemberRequest(email = "p@x.io")).isEmpty())
        assertEquals(setOf("email"), GroupValidation.addMemberErrors(AddMemberRequest(email = "nope")).keys)
    }
}
