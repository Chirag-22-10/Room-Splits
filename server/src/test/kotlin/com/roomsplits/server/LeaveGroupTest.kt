package com.roomsplits.server

import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.MemberRole
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class LeaveGroupTest {
    @Test
    fun membersCanLeaveAndLoseAccess() = serverTest { client ->
        val asha = client.signup()
        val rahul = client.signup(name = "Rahul", email = "rahul@example.com")
        val group = client.post("/groups") {
            auth(asha)
            json(CreateGroupRequest(Uuid.random().toString(), "Flat", GroupType.HOME, "INR"))
        }.body<Group>()
        client.post("/groups/${group.id}/members") {
            auth(asha)
            json(AddMemberRequest(email = "rahul@example.com"))
        }

        assertEquals(HttpStatusCode.NoContent, client.post("/groups/${group.id}/leave") { auth(rahul) }.status)
        assertEquals(HttpStatusCode.NotFound, client.get("/groups/${group.id}") { auth(rahul) }.status)
        assertEquals(
            listOf("Asha Mehta"),
            client.get("/groups/${group.id}") {
                auth(asha)
            }.body<Group>().members.map { it.name },
        )
    }

    @Test
    fun ownerLeavingHandsOverOwnership() = serverTest { client ->
        val asha = client.signup()
        val rahul = client.signup(name = "Rahul", email = "rahul@example.com")
        val group = client.post("/groups") {
            auth(asha)
            json(CreateGroupRequest(Uuid.random().toString(), "Flat", GroupType.HOME, "INR"))
        }.body<Group>()
        client.post("/groups/${group.id}/members") {
            auth(asha)
            json(AddMemberRequest(name = "Placeholder Pat"))
        }
        client.post("/groups/${group.id}/members") {
            auth(asha)
            json(AddMemberRequest(email = "rahul@example.com"))
        }

        client.post("/groups/${group.id}/leave") { auth(asha) }

        val after = client.get("/groups/${group.id}") { auth(rahul) }.body<Group>()
        assertEquals(
            MemberRole.OWNER,
            after.members.single {
                it.name == "Rahul"
            }.role,
            "Placeholders can't own groups",
        )
        assertTrue(after.members.none { it.name == "Asha Mehta" })
    }

    @Test
    fun soleOwnerIsToldToDeleteInstead() = serverTest { client ->
        val asha = client.signup()
        val group = client.post("/groups") {
            auth(asha)
            json(CreateGroupRequest(Uuid.random().toString(), "Solo", GroupType.OTHER, "INR"))
        }.body<Group>()
        val response = client.post("/groups/${group.id}/leave") { auth(asha) }
        assertEquals(HttpStatusCode.Conflict, response.status)
        assertTrue(response.body<ApiErrorBody>().message.contains("Delete the group"))
    }
}
