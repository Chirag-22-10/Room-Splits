package com.roomsplits.server

import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.api.SettlementRequest
import com.roomsplits.shared.model.ActivityDetails
import com.roomsplits.shared.model.ActivityPage
import com.roomsplits.shared.model.ActivityType
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Payment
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

class ActivityRoutesTest {
    // Starts in the past: tokens are checked against the real clock, so "issued at" must never be in the future.
    private val clock = TestClock(Clock.System.now() - 5.minutes)

    private class Flat(val asha: AuthResponse, val rahul: AuthResponse, val group: Group) {
        val ashaId get() = group.memberFor(asha.user.id)!!.id
        val rahulId get() = group.memberFor(rahul.user.id)!!.id
    }

    /** Every request moves the clock on a second, so the feed order is unambiguous. */
    private suspend fun <T> step(block: suspend () -> T): T = block().also { clock.advance(1.seconds) }

    private suspend fun HttpClient.flat(): Flat {
        val asha = step { signup() }
        val rahul = step { signup(name = "Rahul", email = "rahul@example.com") }
        val created = step {
            post("/groups") {
                auth(asha)
                json(CreateGroupRequest(Uuid.random().toString(), "Flat 4B", GroupType.HOME, "INR"))
            }.body<Group>()
        }
        val group = step {
            post("/groups/${created.id}/members") {
                auth(asha)
                json(AddMemberRequest(email = "rahul@example.com"))
            }.body<Group>()
        }
        return Flat(asha, rahul, group)
    }

    private suspend fun HttpClient.expense(flat: Flat, by: AuthResponse, description: String = "Dinner"): Expense =
        step {
            post("/groups/${flat.group.id}/expenses") {
                auth(by)
                json(
                    ExpenseRequest(
                        Uuid.random().toString(),
                        description,
                        60000,
                        "INR",
                        LocalDate(2026, 12, 1),
                        SplitMode.EQUAL,
                        listOf(Payment(flat.rahulId, 60000)),
                        listOf(SplitInput(flat.ashaId), SplitInput(flat.rahulId)),
                    ),
                )
            }.body()
        }

    private suspend fun HttpClient.feed(session: AuthResponse, before: String? = null, limit: Int = 30): ActivityPage =
        get("/activity?limit=$limit" + (before?.let { "&before=$it" } ?: "")) { auth(session) }.body()

    @Test
    fun theFeedShowsWhatOtherMembersDid() = serverTest(clock = clock) { client ->
        val flat = client.flat()
        client.expense(flat, by = flat.rahul)
        step {
            client.post("/groups/${flat.group.id}/settlements") {
                auth(flat.rahul)
                json(
                    SettlementRequest(
                        Uuid.random().toString(),
                        flat.ashaId,
                        flat.rahulId,
                        30000,
                        "INR",
                        LocalDate(2026, 12, 2),
                    ),
                )
            }
        }

        val items = client.feed(flat.asha).items
        assertEquals(
            listOf(
                ActivityType.PAYMENT_ADDED,
                ActivityType.EXPENSE_ADDED,
                ActivityType.MEMBER_ADDED,
                ActivityType.GROUP_CREATED,
            ),
            items.map { it.type },
        )
        val (payment, expense, added, created) = items
        assertEquals("Rahul", expense.actorName, "Done by another member, seen by Asha")
        assertEquals(ActivityDetails(description = "Dinner", amount = 60000, currency = "INR"), expense.details)
        assertEquals("Flat 4B", expense.groupName)
        assertEquals(
            ActivityDetails(amount = 30000, currency = "INR", memberName = "Asha Mehta", otherMemberName = "Rahul"),
            payment.details,
        )
        assertEquals("Rahul", added.details.memberName)
        assertEquals("Flat 4B", created.details.description)
        assertEquals(flat.asha.user.id, created.actorUserId)
    }

    @Test
    fun editsDeletesAndRestoresAreRecorded() = serverTest(clock = clock) { client ->
        val flat = client.flat()
        val dinner = client.expense(flat, by = flat.asha)
        val path = "/groups/${flat.group.id}/expenses/${dinner.id}"
        step { client.delete(path) { auth(flat.rahul) } }
        step { client.post("$path/restore") { auth(flat.asha) } }
        val types = client.feed(flat.rahul).items.map { it.type }.take(3)
        assertEquals(
            listOf(ActivityType.EXPENSE_RESTORED, ActivityType.EXPENSE_DELETED, ActivityType.EXPENSE_ADDED),
            types,
        )
    }

    @Test
    fun pagesFollowOnWithoutGapsOrRepeats() = serverTest(clock = clock) { client ->
        val flat = client.flat()
        repeat(5) { client.expense(flat, by = flat.asha, description = "Bill $it") }

        val seen = mutableListOf<String>()
        var cursor: String? = null
        var pages = 0
        do {
            val page = client.feed(flat.asha, before = cursor, limit = 3)
            seen += page.items.map { it.id }
            cursor = page.nextCursor
            pages++
        } while (cursor != null)
        assertEquals(3, pages)
        assertEquals(7, seen.size, "5 expenses + member added + group created")
        assertEquals(seen.toSet().size, seen.size)

        // Activity that happens while paging doesn't shift older pages.
        val first = client.feed(flat.asha, limit = 3)
        client.expense(flat, by = flat.rahul, description = "Late")
        assertEquals(
            client.feed(flat.asha, before = first.nextCursor, limit = 3).items.map { it.id },
            seen.subList(3, 6),
        )
    }

    @Test
    fun theFeedOnlyCoversYourGroups() = serverTest(clock = clock) { client ->
        val flat = client.flat()
        val outsider = step { client.signup(name = "Vik", email = "vik@example.com") }
        assertTrue(client.feed(outsider).items.isEmpty())
        assertNull(client.feed(outsider).nextCursor)

        step { client.post("/groups/${flat.group.id}/leave") { auth(flat.rahul) } }
        assertTrue(client.feed(flat.rahul).items.isEmpty(), "Leaving a group hides its activity")
        assertEquals(ActivityType.MEMBER_LEFT, client.feed(flat.asha).items.first().type)
    }

    @Test
    fun badCursorsAreRejected() = serverTest(clock = clock) { client ->
        val asha = client.signup()
        assertEquals(HttpStatusCode.UnprocessableEntity, client.get("/activity?before=nonsense") { auth(asha) }.status)
    }
}
