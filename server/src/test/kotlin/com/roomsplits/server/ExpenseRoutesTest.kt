package com.roomsplits.server

import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseCategory
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.split.SplitInput
import com.roomsplits.shared.split.SplitMode
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class ExpenseRoutesTest {
    /** Asha (owner), Rahul (account) and Meera (placeholder) share a flat. */
    private class Flat(val asha: AuthResponse, val rahul: AuthResponse, val group: Group) {
        val ashaId get() = group.memberFor(asha.user.id)!!.id
        val rahulId get() = group.memberFor(rahul.user.id)!!.id
        val meeraId get() = group.members.single { it.isPlaceholder }.id
    }

    private suspend fun HttpClient.flat(): Flat {
        val asha = signup()
        val rahul = signup(name = "Rahul", email = "rahul@example.com")
        val created = post("/groups") {
            auth(asha)
            json(CreateGroupRequest(Uuid.random().toString(), "Flat 4B", GroupType.HOME, "INR"))
        }.body<Group>()
        post("/groups/${created.id}/members") {
            auth(asha)
            json(AddMemberRequest(email = "rahul@example.com"))
        }
        val group = post("/groups/${created.id}/members") {
            auth(asha)
            json(AddMemberRequest(name = "Meera"))
        }
            .body<Group>()
        return Flat(asha, rahul, group)
    }

    private fun Flat.groceries(
        amount: Long = 100_00,
        mode: SplitMode = SplitMode.EQUAL,
        splits: List<SplitInput> = listOf(SplitInput(ashaId), SplitInput(rahulId), SplitInput(meeraId)),
        payers: List<Payment> = listOf(Payment(ashaId, amount)),
        id: String = Uuid.random().toString(),
    ) = ExpenseRequest(
        id = id,
        description = "  Groceries   at DMart ",
        amount = amount,
        currency = "inr",
        date = LocalDate(2026, 12, 5),
        splitMode = mode,
        payers = payers,
        splits = splits,
    )

    private suspend fun HttpClient.add(flat: Flat, request: ExpenseRequest, session: AuthResponse = flat.asha) =
        post("/groups/${flat.group.id}/expenses") {
            auth(session)
            json(request)
        }

    @Test
    fun addingAnEqualExpenseComputesEveryShare() = serverTest { client ->
        val flat = client.flat()
        val response = client.add(flat, flat.groceries())
        assertEquals(HttpStatusCode.Created, response.status)
        val expense = response.body<Expense>()

        assertEquals("Groceries at DMart", expense.description)
        assertEquals("INR", expense.currency)
        assertEquals(listOf(3334L, 3333, 3333), expense.splits.map { it.amount })
        assertEquals(listOf(flat.ashaId, flat.rahulId, flat.meeraId), expense.splits.map { it.memberId })
        assertEquals(flat.asha.user.id, expense.createdBy)
        // Asha paid 100 and owes 33.34, so she's owed 66.66. Meera (a placeholder) owes like anyone else.
        assertEquals(-6666L, expense.netFor(flat.ashaId))
        assertEquals(3333L, expense.netFor(flat.meeraId))

        val listed = client.get("/groups/${flat.group.id}/expenses") { auth(flat.rahul) }.body<List<Expense>>()
        assertEquals(listOf(expense), listed)
    }

    @Test
    fun everySplitModeIsStored() = serverTest { client ->
        val flat = client.flat()
        val exact = client.add(
            flat,
            flat.groceries(
                mode = SplitMode.EXACT,
                splits = listOf(SplitInput(flat.ashaId, 70_00), SplitInput(flat.rahulId, 30_00)),
            ),
        ).body<Expense>()
        assertEquals(listOf(70_00L, 30_00), exact.splits.map { it.amount })

        val percent = client.add(
            flat,
            flat.groceries(
                mode = SplitMode.PERCENT,
                splits = listOf(SplitInput(flat.ashaId, 2500), SplitInput(flat.rahulId, 7500)),
            ),
        ).body<Expense>()
        assertEquals(listOf(25_00L, 75_00), percent.splits.map { it.amount })
        assertEquals(listOf(2500L, 7500), percent.splits.map { it.value })

        val shares = client.add(
            flat,
            flat.groceries(
                amount = 300_01,
                mode = SplitMode.SHARES,
                splits = listOf(SplitInput(flat.ashaId, 2), SplitInput(flat.rahulId, 1)),
            ),
        ).body<Expense>()
        assertEquals(listOf(200_01L, 100_00), shares.splits.map { it.amount })
    }

    @Test
    fun multiplePayersMustCoverTheTotal() = serverTest { client ->
        val flat = client.flat()
        val ok = client.add(
            flat,
            flat.groceries(payers = listOf(Payment(flat.ashaId, 60_00), Payment(flat.rahulId, 40_00))),
        ).body<Expense>()
        assertEquals(listOf(60_00L, 40_00), ok.payers.map { it.amount })

        val short = client.add(flat, flat.groceries(payers = listOf(Payment(flat.ashaId, 90_00))))
        assertEquals(HttpStatusCode.UnprocessableEntity, short.status)
        assertEquals("₹10.00 of the total still needs a payer.", short.body<ApiErrorBody>().fields["payers"])
    }

    @Test
    fun invalidSplitsAreRejectedWithFieldMessages() = serverTest { client ->
        val flat = client.flat()
        val badExact = client.add(
            flat,
            flat.groceries(
                mode = SplitMode.EXACT,
                splits = listOf(SplitInput(flat.ashaId, 50_00), SplitInput(flat.rahulId, 30_00)),
            ),
        )
        assertEquals(HttpStatusCode.UnprocessableEntity, badExact.status)
        assertEquals("₹20.00 left to assign.", badExact.body<ApiErrorBody>().fields["splits"])

        val badPercent = client.add(
            flat,
            flat.groceries(
                mode = SplitMode.PERCENT,
                splits = listOf(SplitInput(flat.ashaId, 5000), SplitInput(flat.rahulId, 6000)),
            ),
        )
        assertEquals("10% over 100%.", badPercent.body<ApiErrorBody>().fields["splits"])

        val stranger = client.add(flat, flat.groceries(splits = listOf(SplitInput(Uuid.random().toString()))))
        assertEquals("Someone in the split isn't in this group.", stranger.body<ApiErrorBody>().fields["splits"])

        val empty = client.add(flat, flat.groceries(amount = 0).copy(description = " ", currency = "XXX"))
        val fields = empty.body<ApiErrorBody>().fields
        assertEquals(setOf("description", "amount", "currency"), fields.keys)

        assertTrue(client.get("/groups/${flat.group.id}/expenses") { auth(flat.asha) }.body<List<Expense>>().isEmpty())
    }

    @Test
    fun retryingACreateDoesNotDuplicate() = serverTest { client ->
        val flat = client.flat()
        val request = flat.groceries()
        val first = client.add(flat, request).body<Expense>()
        val retry = client.add(flat, request)
        assertEquals(HttpStatusCode.Created, retry.status)
        assertEquals(first, retry.body<Expense>())
        assertEquals(1, client.get("/groups/${flat.group.id}/expenses") { auth(flat.asha) }.body<List<Expense>>().size)
    }

    @Test
    fun anyMemberCanEditAndSharesAreRecomputed() = serverTest { client ->
        val flat = client.flat()
        val expense = client.add(flat, flat.groceries()).body<Expense>()
        val edited = client.patch("/groups/${flat.group.id}/expenses/${expense.id}") {
            auth(flat.rahul)
            json(
                flat.groceries(amount = 90_00, splits = listOf(SplitInput(flat.ashaId), SplitInput(flat.rahulId)))
                    .copy(description = "Groceries (fixed)", notes = "Forgot the milk"),
            )
        }
        assertEquals(HttpStatusCode.OK, edited.status)
        val body = edited.body<Expense>()
        assertEquals("Groceries (fixed)", body.description)
        assertEquals("Forgot the milk", body.notes)
        assertEquals(listOf(45_00L, 45_00), body.splits.map { it.amount })
        assertEquals(expense.createdAt, body.createdAt)
        assertEquals(body, client.get("/groups/${flat.group.id}/expenses/${expense.id}") { auth(flat.asha) }.body())
    }

    @Test
    fun deletedExpensesDisappear() = serverTest { client ->
        val flat = client.flat()
        val expense = client.add(flat, flat.groceries()).body<Expense>()
        val path = "/groups/${flat.group.id}/expenses/${expense.id}"
        assertEquals(HttpStatusCode.NoContent, client.delete(path) { auth(flat.rahul) }.status)
        assertEquals(HttpStatusCode.NotFound, client.get(path) { auth(flat.asha) }.status)
        assertEquals(HttpStatusCode.NotFound, client.delete(path) { auth(flat.asha) }.status)
        assertTrue(client.get("/groups/${flat.group.id}/expenses") { auth(flat.asha) }.body<List<Expense>>().isEmpty())
    }

    @Test
    fun categoriesAreStoredAndDefaultToGeneral() = serverTest { client ->
        val flat = client.flat()
        val plain = client.add(flat, flat.groceries()).body<Expense>()
        assertEquals(ExpenseCategory.GENERAL, plain.category)
        val tagged = client.add(flat, flat.groceries().copy(category = ExpenseCategory.GROCERIES)).body<Expense>()
        assertEquals(ExpenseCategory.GROCERIES, tagged.category)
        val path = "/groups/${flat.group.id}/expenses/${tagged.id}"
        val edited = client.patch(path) {
            auth(flat.asha)
            json(ExpenseRequest.from(tagged).copy(category = ExpenseCategory.HOUSEHOLD))
        }.body<Expense>()
        assertEquals(ExpenseCategory.HOUSEHOLD, edited.category)
    }

    @Test
    fun deletedExpensesCanBeRestored() = serverTest { client ->
        val flat = client.flat()
        val request = flat.groceries()
        val expense = client.add(flat, request).body<Expense>()
        val path = "/groups/${flat.group.id}/expenses/${expense.id}"
        client.delete(path) { auth(flat.asha) }

        // Re-sending the original create must not resurrect it silently.
        assertEquals(HttpStatusCode.Conflict, client.add(flat, request).status)

        val restored = client.post("$path/restore") { auth(flat.rahul) }
        assertEquals(HttpStatusCode.OK, restored.status)
        assertEquals(expense.splits, restored.body<Expense>().splits)
        assertEquals(
            listOf(expense.id),
            client.get("/groups/${flat.group.id}/expenses") {
                auth(flat.asha)
            }.body<List<Expense>>().map { it.id },
        )
        // Restoring twice is harmless.
        assertEquals(HttpStatusCode.OK, client.post("$path/restore") { auth(flat.asha) }.status)
    }

    @Test
    fun restoringIsRefusedWhenSomeoneHasLeft() = serverTest { client ->
        val flat = client.flat()
        val expense = client.add(flat, flat.groceries()).body<Expense>()
        val path = "/groups/${flat.group.id}/expenses/${expense.id}"
        client.delete(path) { auth(flat.asha) }
        client.delete("/groups/${flat.group.id}/members/${flat.meeraId}") { auth(flat.asha) }
        val response = client.post("$path/restore") { auth(flat.asha) }
        assertEquals(HttpStatusCode.Conflict, response.status)
        assertEquals(
            "Someone in this expense has left the group, so it can't be restored.",
            response.body<ApiErrorBody>().message,
        )
    }

    @Test
    fun expensesArePrivateToTheGroup() = serverTest { client ->
        val flat = client.flat()
        val expense = client.add(flat, flat.groceries()).body<Expense>()
        val outsider = client.signup(name = "Vik", email = "vik@example.com")
        val base = "/groups/${flat.group.id}/expenses"
        assertEquals(HttpStatusCode.NotFound, client.get(base) { auth(outsider) }.status)
        assertEquals(HttpStatusCode.NotFound, client.get("$base/${expense.id}") { auth(outsider) }.status)
        assertEquals(HttpStatusCode.NotFound, client.add(flat, flat.groceries(), session = outsider).status)
        assertEquals(HttpStatusCode.NotFound, client.delete("$base/${expense.id}") { auth(outsider) }.status)

        // An expense id from one group can't be reached through another group.
        val other = client.post("/groups") {
            auth(flat.asha)
            json(CreateGroupRequest(Uuid.random().toString(), "Goa", GroupType.TRIP, "INR"))
        }.body<Group>()
        assertEquals(
            HttpStatusCode.NotFound,
            client.get("/groups/${other.id}/expenses/${expense.id}") {
                auth(flat.asha)
            }.status,
        )
    }

    @Test
    fun listIsNewestFirst() = serverTest { client ->
        val flat = client.flat()
        client.add(flat, flat.groceries().copy(description = "Old", date = LocalDate(2026, 11, 1)))
        client.add(flat, flat.groceries().copy(description = "New", date = LocalDate(2026, 12, 1)))
        client.add(flat, flat.groceries().copy(description = "Middle", date = LocalDate(2026, 11, 15)))
        val names = client.get("/groups/${flat.group.id}/expenses") { auth(flat.asha) }.body<List<Expense>>()
            .map { it.description }
        assertEquals(listOf("New", "Middle", "Old"), names)
    }
}
