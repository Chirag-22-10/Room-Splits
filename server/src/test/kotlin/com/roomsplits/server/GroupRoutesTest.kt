package com.roomsplits.server

import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.UpdateGroupRequest
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.MemberRole
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class GroupRoutesTest {
    private suspend fun HttpClient.createGroup(
        session: AuthResponse,
        name: String = "Flat 4B",
        id: String = Uuid.random().toString(),
    ) = post("/groups") {
        auth(session)
        json(CreateGroupRequest(id, name, GroupType.HOME, "inr"))
    }

    @Test
    fun creatorBecomesOwnerAndSeesTheGroup() = serverTest { client ->
        val asha = client.signup()
        val response = client.createGroup(asha)
        assertEquals(HttpStatusCode.Created, response.status)
        val group = response.body<Group>()
        assertEquals("Flat 4B", group.name)
        assertEquals("INR", group.currency)
        assertEquals(listOf(MemberRole.OWNER), group.members.map { it.role })
        assertEquals(asha.user.id, group.members.single().userId)

        assertEquals(listOf(group), client.get("/groups") { auth(asha) }.body<List<Group>>())
    }

    @Test
    fun creatingTwiceWithTheSameIdIsIdempotent() = serverTest { client ->
        val asha = client.signup()
        val id = Uuid.random().toString()
        val first = client.createGroup(asha, id = id).body<Group>()
        val retry = client.createGroup(asha, id = id).body<Group>()
        assertEquals(first, retry)
        assertEquals(1, client.get("/groups") { auth(asha) }.body<List<Group>>().size)
    }

    @Test
    fun groupsArePrivateToMembers() = serverTest { client ->
        val asha = client.signup()
        val rahul = client.signup(name = "Rahul", email = "rahul@example.com")
        val group = client.createGroup(asha).body<Group>()

        assertEquals(HttpStatusCode.NotFound, client.get("/groups/${group.id}") { auth(rahul) }.status)
        assertEquals(emptyList(), client.get("/groups") { auth(rahul) }.body<List<Group>>())
        assertEquals(HttpStatusCode.NotFound, client.get("/groups/not-a-uuid") { auth(asha) }.status)
    }

    @Test
    fun addingByEmailLinksAccountsAndOtherwiseCreatesPlaceholders() = serverTest { client ->
        val asha = client.signup()
        val rahul = client.signup(name = "Rahul Verma", email = "rahul@example.com")
        val group = client.createGroup(asha).body<Group>()

        val withRahul = client.post("/groups/${group.id}/members") {
            auth(asha)
            json(AddMemberRequest(email = "RAHUL@example.com"))
        }.body<Group>()
        val linked = withRahul.members.single { it.name == "Rahul Verma" }
        assertEquals(rahul.user.id, linked.userId)

        val withPlaceholder = client.post("/groups/${group.id}/members") {
            auth(asha)
            json(AddMemberRequest(name = "Priya"))
        }.body<Group>()
        assertTrue(withPlaceholder.members.single { it.name == "Priya" }.isPlaceholder)

        // Rahul can now see the group too.
        assertEquals(group.id, client.get("/groups") { auth(rahul) }.body<List<Group>>().single().id)

        val duplicate = client.post("/groups/${group.id}/members") {
            auth(asha)
            json(AddMemberRequest(email = "rahul@example.com"))
        }
        assertEquals(HttpStatusCode.Conflict, duplicate.status)
    }

    @Test
    fun removingMembersKeepsTheOwner() = serverTest { client ->
        val asha = client.signup()
        val group = client.createGroup(asha).body<Group>()
        val withPriya = client.post("/groups/${group.id}/members") {
            auth(asha)
            json(AddMemberRequest(name = "Priya"))
        }.body<Group>()
        val priya = withPriya.members.single { it.name == "Priya" }
        val owner = withPriya.members.single { it.role == MemberRole.OWNER }

        val afterRemove = client.delete("/groups/${group.id}/members/${priya.id}") { auth(asha) }.body<Group>()
        assertEquals(listOf(owner.id), afterRemove.members.map { it.id })

        val removeOwner = client.delete("/groups/${group.id}/members/${owner.id}") { auth(asha) }
        assertEquals(HttpStatusCode.Conflict, removeOwner.status)
    }

    @Test
    fun updatesAndValidation() = serverTest { client ->
        val asha = client.signup()
        val group = client.createGroup(asha).body<Group>()

        val updated = client.patch("/groups/${group.id}") {
            auth(asha)
            json(UpdateGroupRequest(name = "Goa trip", type = GroupType.TRIP, simplifyDebts = false))
        }.body<Group>()
        assertEquals("Goa trip", updated.name)
        assertEquals(GroupType.TRIP, updated.type)
        assertEquals(false, updated.simplifyDebts)

        val invalid = client.patch("/groups/${group.id}") {
            auth(asha)
            json(UpdateGroupRequest(name = " ", currency = "XYZ"))
        }
        assertEquals(setOf("name", "currency"), invalid.body<ApiErrorBody>().fields.keys)

        val badCreate = client.post("/groups") {
            auth(asha)
            json(CreateGroupRequest("not-a-uuid", "Ok", GroupType.OTHER, "INR"))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, badCreate.status)
    }

    @Test
    fun onlyTheOwnerCanDelete() = serverTest { client ->
        val asha = client.signup()
        val rahul = client.signup(name = "Rahul", email = "rahul@example.com")
        val group = client.createGroup(asha).body<Group>()
        client.post("/groups/${group.id}/members") {
            auth(asha)
            json(AddMemberRequest(email = "rahul@example.com"))
        }

        assertEquals(HttpStatusCode.Forbidden, client.delete("/groups/${group.id}") { auth(rahul) }.status)
        assertEquals(HttpStatusCode.NoContent, client.delete("/groups/${group.id}") { auth(asha) }.status)
        assertEquals(HttpStatusCode.NotFound, client.get("/groups/${group.id}") { auth(asha) }.status)
        assertNull(client.get("/groups") { auth(rahul) }.body<List<Group>>().firstOrNull())
    }
}
