package com.roomsplits.server

import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.api.SettlementRequest
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.model.Settlement
import com.roomsplits.shared.split.SplitInput
import com.roomsplits.shared.split.SplitMode
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class SettlementRoutesTest {
    private class Flat(val asha: AuthResponse, val rahul: AuthResponse, val group: Group) {
        val ashaId get() = group.memberFor(asha.user.id)!!.id
        val rahulId get() = group.memberFor(rahul.user.id)!!.id
        val base get() = "/groups/${group.id}/settlements"
    }

    private suspend fun HttpClient.flat(): Flat {
        val asha = signup()
        val rahul = signup(name = "Rahul", email = "rahul@example.com")
        val created = post("/groups") {
            auth(asha)
            json(CreateGroupRequest(Uuid.random().toString(), "Flat", GroupType.HOME, "INR"))
        }.body<Group>()
        val group = post("/groups/${created.id}/members") {
            auth(asha)
            json(AddMemberRequest(email = "rahul@example.com"))
        }
            .body<Group>()
        return Flat(asha, rahul, group)
    }

    private fun Flat.payment(
        amount: Long = 5000,
        from: String = rahulId,
        to: String = ashaId,
        id: String = Uuid.random().toString(),
    ) = SettlementRequest(id, from, to, amount, "inr", LocalDate(2026, 12, 5), note = " Rent share ", method = "UPI")

    private suspend fun HttpClient.record(flat: Flat, request: SettlementRequest, session: AuthResponse = flat.rahul) =
        post(flat.base) {
            auth(session)
            json(request)
        }

    /** Asha pays ₹100 for both of them: Rahul owes her ₹50. */
    private suspend fun HttpClient.dinner(flat: Flat): Expense = post("/groups/${flat.group.id}/expenses") {
        auth(flat.asha)
        json(
            ExpenseRequest(
                Uuid.random().toString(),
                "Dinner",
                10000,
                "INR",
                LocalDate(2026, 12, 1),
                SplitMode.EQUAL,
                listOf(Payment(flat.ashaId, 10000)),
                listOf(SplitInput(flat.ashaId), SplitInput(flat.rahulId)),
            ),
        )
    }.body()

    @Test
    fun paymentsAreRecordedAndListed() = serverTest { client ->
        val flat = client.flat()
        val response = client.record(flat, flat.payment())
        assertEquals(HttpStatusCode.Created, response.status)
        val settlement = response.body<Settlement>()
        assertEquals(flat.rahulId, settlement.fromMemberId)
        assertEquals("INR", settlement.currency)
        assertEquals("Rent share", settlement.note)
        assertEquals("UPI", settlement.method)
        assertEquals(flat.rahul.user.id, settlement.createdBy)
        assertEquals(listOf(settlement), client.get(flat.base) { auth(flat.asha) }.body<List<Settlement>>())
    }

    @Test
    fun invalidPaymentsAreRejected() = serverTest { client ->
        val flat = client.flat()
        val self = client.record(flat, flat.payment(to = flat.rahulId))
        assertEquals(HttpStatusCode.UnprocessableEntity, self.status)
        assertEquals("Someone can't pay themselves.", self.body<ApiErrorBody>().fields["to"])
        val stranger = client.record(flat, flat.payment(to = Uuid.random().toString()))
        assertEquals("Choose who was paid.", stranger.body<ApiErrorBody>().fields["to"])
        val zero = client.record(flat, flat.payment(amount = 0))
        assertEquals("Enter an amount greater than zero.", zero.body<ApiErrorBody>().fields["amount"])
        assertTrue(client.get(flat.base) { auth(flat.asha) }.body<List<Settlement>>().isEmpty())
    }

    @Test
    fun retriesDoNotDuplicateAndDeletesStick() = serverTest { client ->
        val flat = client.flat()
        val request = flat.payment()
        val first = client.record(flat, request).body<Settlement>()
        assertEquals(first, client.record(flat, request).body<Settlement>())
        assertEquals(1, client.get(flat.base) { auth(flat.asha) }.body<List<Settlement>>().size)

        assertEquals(HttpStatusCode.NoContent, client.delete("${flat.base}/${first.id}") { auth(flat.asha) }.status)
        assertTrue(client.get(flat.base) { auth(flat.asha) }.body<List<Settlement>>().isEmpty())
        assertEquals(HttpStatusCode.NotFound, client.delete("${flat.base}/${first.id}") { auth(flat.asha) }.status)
        assertEquals(
            HttpStatusCode.Conflict,
            client.record(flat, request).status,
            "A deleted payment isn't resurrected",
        )
    }

    @Test
    fun paymentsArePrivateToTheGroup() = serverTest { client ->
        val flat = client.flat()
        val settlement = client.record(flat, flat.payment()).body<Settlement>()
        val outsider = client.signup(name = "Vik", email = "vik@example.com")
        assertEquals(HttpStatusCode.NotFound, client.get(flat.base) { auth(outsider) }.status)
        assertEquals(HttpStatusCode.NotFound, client.record(flat, flat.payment(), session = outsider).status)
        assertEquals(HttpStatusCode.NotFound, client.delete("${flat.base}/${settlement.id}") { auth(outsider) }.status)
    }

    @Test
    fun nobodyLeavesOrIsRemovedWhileMoneyIsOutstanding() = serverTest { client ->
        val flat = client.flat()
        client.dinner(flat)

        val leave = client.post("/groups/${flat.group.id}/leave") { auth(flat.rahul) }
        assertEquals(HttpStatusCode.Conflict, leave.status)
        assertEquals("You still owe ₹50.00. Settle up before leaving.", leave.body<ApiErrorBody>().message)

        val remove = client.delete("/groups/${flat.group.id}/members/${flat.rahulId}") { auth(flat.asha) }
        assertEquals(HttpStatusCode.Conflict, remove.status)
        assertEquals("Rahul still owes ₹50.00. Settle up before removing them.", remove.body<ApiErrorBody>().message)

        // Paying half isn't enough; paying the rest is.
        client.record(flat, flat.payment(amount = 2500))
        assertEquals(HttpStatusCode.Conflict, client.post("/groups/${flat.group.id}/leave") { auth(flat.rahul) }.status)
        client.record(flat, flat.payment(amount = 2500))
        assertEquals(
            HttpStatusCode.NoContent,
            client.post("/groups/${flat.group.id}/leave") {
                auth(flat.rahul)
            }.status,
        )
    }

    @Test
    fun theCreditorIsToldTheyAreStillOwed() = serverTest { client ->
        val flat = client.flat()
        client.dinner(flat)
        // Asha owns the group; hand-over needs Rahul, so check the message by having her try to leave.
        val leave = client.post("/groups/${flat.group.id}/leave") { auth(flat.asha) }
        assertEquals("You're still owed ₹50.00. Settle up before leaving.", leave.body<ApiErrorBody>().message)
    }

    @Test
    fun deletedExpensesAndPaymentsDoNotCount() = serverTest { client ->
        val flat = client.flat()
        val dinner = client.dinner(flat)
        val payment = client.record(flat, flat.payment(amount = 1000)).body<Settlement>()
        client.delete("/groups/${flat.group.id}/expenses/${dinner.id}") { auth(flat.asha) }
        // Without the dinner, the ₹10 payment is all that's left: Rahul is owed it.
        assertEquals(HttpStatusCode.Conflict, client.post("/groups/${flat.group.id}/leave") { auth(flat.rahul) }.status)
        client.delete("${flat.base}/${payment.id}") { auth(flat.asha) }
        assertEquals(
            HttpStatusCode.NoContent,
            client.post("/groups/${flat.group.id}/leave") {
                auth(flat.rahul)
            }.status,
        )
    }
}
