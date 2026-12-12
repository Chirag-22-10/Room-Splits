package com.roomsplits.server

import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.api.GroupInvite
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.split.SplitInput
import com.roomsplits.shared.split.SplitMode
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class FriendRoutesTest {
    @Test
    fun addingAFriendCreatesOneSharedOneToOneGroup() = serverTest { client ->
        val asha = client.signup()
        val rahul = client.signup(name = "Rahul", email = "rahul@example.com")
        val response = client.post("/friends") {
            auth(asha)
            json(AddMemberRequest(email = "Rahul@Example.com"))
        }
        assertEquals(HttpStatusCode.Created, response.status)
        val direct = response.body<Group>()
        assertEquals(GroupType.DIRECT, direct.type)
        assertEquals("Asha Mehta & Rahul", direct.name)
        assertEquals(listOf(asha.user.id, rahul.user.id), direct.members.map { it.userId })
        assertEquals(rahul.user.id, direct.otherMember(asha.user.id)?.userId)

        // Either side asking again gets the same group, never a second one.
        assertEquals(
            direct.id,
            client.post("/friends") {
                auth(asha)
                json(AddMemberRequest(email = "rahul@example.com"))
            }.body<Group>().id,
        )
        assertEquals(
            direct.id,
            client.post("/friends") {
                auth(rahul)
                json(AddMemberRequest(email = "asha@example.com"))
            }.body<Group>().id,
        )
        assertEquals(listOf(direct.id), client.get("/groups") { auth(rahul) }.body<List<Group>>().map { it.id })
    }

    @Test
    fun friendsWithoutAnAccountArePlaceholders() = serverTest { client ->
        val asha = client.signup()
        val meera = client.post("/friends") {
            auth(asha)
            json(AddMemberRequest(name = "Meera"))
        }.body<Group>()
        assertNull(meera.otherMember(asha.user.id)?.userId)
        assertEquals(
            meera.id,
            client.post("/friends") {
                auth(asha)
                json(AddMemberRequest(name = "meera"))
            }.body<Group>().id,
        )
        val other = client.post("/friends") {
            auth(asha)
            json(AddMemberRequest(name = "Meera K", email = "meera@example.com"))
        }
            .body<Group>()
        assertEquals(
            other.id,
            client.post("/friends") {
                auth(asha)
                json(AddMemberRequest(email = "meera@example.com"))
            }.body<Group>().id,
        )
    }

    @Test
    fun oneToOneGroupsStayAtTwoPeople() = serverTest { client ->
        val asha = client.signup()
        val direct = client.post("/friends") {
            auth(asha)
            json(AddMemberRequest(name = "Meera"))
        }.body<Group>()
        val more = client.post("/groups/${direct.id}/members") {
            auth(asha)
            json(AddMemberRequest(name = "Vik"))
        }
        assertEquals(HttpStatusCode.Conflict, more.status)

        // The invite brings in the friend it was made for (whatever email they use), and nobody else.
        val invite = client.post("/groups/${direct.id}/invites") { auth(asha) }.body<GroupInvite>()
        val meera = client.signup(name = "Meera Iyer", email = "meera.iyer@example.com")
        val joined = client.post("/invites/${invite.code}/accept") { auth(meera) }.body<Group>()
        assertEquals(meera.user.id, joined.otherMember(asha.user.id)?.userId)
        val stranger = client.signup(name = "Vik", email = "vik@example.com")
        val refused = client.post("/invites/${invite.code}/accept") { auth(stranger) }
        assertEquals(HttpStatusCode.Conflict, refused.status)
        assertEquals("This invite was for someone else.", refused.body<ApiErrorBody>().message)
    }

    @Test
    fun oneToOneExpensesWorkLikeAnyOther() = serverTest { client ->
        val asha = client.signup()
        client.signup(name = "Rahul", email = "rahul@example.com")
        val direct = client.post("/friends") {
            auth(asha)
            json(AddMemberRequest(email = "rahul@example.com"))
        }.body<Group>()
        val (me, friend) = direct.members.map { it.id }
        val expense = client.post("/groups/${direct.id}/expenses") {
            auth(asha)
            json(
                ExpenseRequest(
                    Uuid.random().toString(),
                    "Movie",
                    50000,
                    "INR",
                    LocalDate(2026, 12, 5),
                    SplitMode.EQUAL,
                    listOf(Payment(me, 50000)),
                    listOf(SplitInput(me), SplitInput(friend)),
                ),
            )
        }.body<Expense>()
        assertEquals(25000L, expense.netFor(friend))
        // And money outstanding blocks leaving, as in any group.
        assertEquals(HttpStatusCode.Conflict, client.post("/groups/${direct.id}/leave") { auth(asha) }.status)
    }

    @Test
    fun invalidFriendRequests() = serverTest { client ->
        val asha = client.signup()
        val self = client.post("/friends") {
            auth(asha)
            json(AddMemberRequest(email = "asha@example.com"))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, self.status)
        assertEquals(
            HttpStatusCode.UnprocessableEntity,
            client.post("/friends") {
                auth(asha)
                json(AddMemberRequest())
            }.status,
        )
        // 1:1 groups are only made through /friends.
        val sneaky = client.post("/groups") {
            auth(asha)
            json(CreateGroupRequest(Uuid.random().toString(), "Us", GroupType.DIRECT, "INR"))
        }
        assertEquals(HttpStatusCode.UnprocessableEntity, sneaky.status)
    }
}
