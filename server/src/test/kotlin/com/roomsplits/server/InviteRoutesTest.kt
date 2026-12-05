package com.roomsplits.server

import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.GroupInvite
import com.roomsplits.shared.api.InvitePreview
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid

class InviteRoutesTest {
    private suspend fun HttpClient.group(owner: AuthResponse): Group = post("/groups") {
        auth(owner)
        json(CreateGroupRequest(Uuid.random().toString(), "Flat 4B", GroupType.HOME, "INR"))
    }.body()

    private suspend fun HttpClient.invite(owner: AuthResponse, group: Group): GroupInvite =
        post("/groups/${group.id}/invites") { auth(owner) }.body()

    @Test
    fun inviteLinksAreStableAndReadable() = serverTest { client ->
        val asha = client.signup()
        val group = client.group(asha)
        val first = client.invite(asha, group)
        val again = client.invite(asha, group)

        assertEquals(first.code, again.code, "One active invite per group")
        assertEquals(8, first.code.length)
        assertTrue(first.code.none { it in "01OIL" }, "No look-alike characters")
        assertEquals("http://localhost:3000/join/${first.code}", first.url)
    }

    @Test
    fun previewThenJoin() = serverTest { client ->
        val asha = client.signup()
        val rahul = client.signup(name = "Rahul", email = "rahul@example.com")
        val group = client.group(asha)
        val invite = client.invite(asha, group)

        // Codes are forgiving about case and dashes.
        val friendly = invite.code.lowercase().chunked(4).joinToString("-")
        val preview = client.get("/invites/$friendly") { auth(rahul) }.body<InvitePreview>()
        assertEquals("Flat 4B", preview.groupName)
        assertEquals("Asha Mehta", preview.invitedBy)
        assertEquals(1, preview.memberCount)
        assertEquals(false, preview.alreadyMember)

        val joined = client.post("/invites/${invite.code}/accept") { auth(rahul) }.body<Group>()
        assertEquals(listOf("Asha Mehta", "Rahul"), joined.members.map { it.name })

        val twice = client.post("/invites/${invite.code}/accept") { auth(rahul) }.body<Group>()
        assertEquals(2, twice.members.size, "Accepting again is harmless")
    }

    @Test
    fun joiningClaimsAMatchingPlaceholder() = serverTest { client ->
        val asha = client.signup()
        val group = client.group(asha)
        client.post("/groups/${group.id}/members") {
            auth(asha)
            json(AddMemberRequest(name = "Priya", email = "priya@example.com"))
        }
        val invite = client.invite(asha, group)
        val priya = client.signup(name = "Priya Nair", email = "priya@example.com")

        val joined = client.post("/invites/${invite.code}/accept") { auth(priya) }.body<Group>()

        assertEquals(2, joined.members.size, "The placeholder became Priya instead of a duplicate")
        val member = joined.members.single { it.email == "priya@example.com" }
        assertEquals(priya.user.id, member.userId)
        assertEquals("Priya Nair", member.name)
    }

    @Test
    fun outsidersCannotCreateInvitesAndBadCodesFail() = serverTest { client ->
        val asha = client.signup()
        val rahul = client.signup(name = "Rahul", email = "rahul@example.com")
        val group = client.group(asha)

        assertEquals(HttpStatusCode.NotFound, client.post("/groups/${group.id}/invites") { auth(rahul) }.status)
        assertEquals(HttpStatusCode.NotFound, client.get("/invites/ZZZZZZZZ") { auth(rahul) }.status)
        assertEquals(HttpStatusCode.NotFound, client.get("/invites/short") { auth(rahul) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/invites/ZZZZZZZZ").status)
    }

    @Test
    fun invitesExpireAndAreReplaced() {
        val clock = TestClock()
        serverTest(clock = clock) { client ->
            val asha = client.signup()
            val rahul = client.signup(name = "Rahul", email = "rahul@example.com")
            val group = client.group(asha)
            val old = client.invite(asha, group)

            clock.advance(15.days)
            assertEquals(HttpStatusCode.NotFound, client.post("/invites/${old.code}/accept") { auth(rahul) }.status)
            val fresh = client.invite(asha, group)
            assertTrue(fresh.code != old.code)
        }
    }
}
