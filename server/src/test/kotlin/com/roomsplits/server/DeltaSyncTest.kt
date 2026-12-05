package com.roomsplits.server

import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.split.SplitInput
import com.roomsplits.shared.split.SplitMode
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

class DeltaSyncTest {
    // In the past, so tokens issued by the test clock are never "from the future" for the JWT checks.
    private val clock = TestClock(Clock.System.now() - 5.minutes)

    @Test
    fun deltasIncludeChangesAndTombstonesAndVersionsGoUp() = serverTest(clock = clock) { client ->
        val asha = client.signup()
        val group = client.post("/groups") {
            auth(asha)
            json(CreateGroupRequest(Uuid.random().toString(), "Flat", GroupType.HOME, "INR"))
        }.body<Group>()
        val me = group.members.single().id
        fun request(id: String, description: String) = ExpenseRequest(
            id,
            description,
            1000,
            "INR",
            LocalDate(2026, 12, 1),
            SplitMode.EQUAL,
            listOf(Payment(me, 1000)),
            listOf(SplitInput(me)),
        )
        val base = "/groups/${group.id}/expenses"
        val old = client.post(base) {
            auth(asha)
            json(request(Uuid.random().toString(), "Old"))
        }.body<Expense>()
        val edited = client.post(base) {
            auth(asha)
            json(request(Uuid.random().toString(), "Will change"))
        }.body<Expense>()
        val gone = client.post(base) {
            auth(asha)
            json(request(Uuid.random().toString(), "Will go"))
        }.body<Expense>()
        assertEquals(1, old.version)

        clock.advance(10.seconds)
        val checkpoint = clock.now
        val changed = client.patch("$base/${edited.id}") {
            auth(asha)
            json(request(edited.id, "Changed"))
        }.body<Expense>()
        assertEquals(2, changed.version)
        client.delete("$base/${gone.id}") { auth(asha) }

        val delta = client.get("$base?updatedSince=$checkpoint") {
            auth(asha)
        }.body<List<Expense>>().associateBy { it.id }
        assertEquals(setOf(edited.id, gone.id), delta.keys, "Unchanged expenses aren't sent again")
        assertEquals("Changed", delta.getValue(edited.id).description)
        assertNull(delta.getValue(edited.id).deletedAt)
        assertNotNull(delta.getValue(gone.id).deletedAt, "Deletions arrive as tombstones")
        assertEquals(2, delta.getValue(gone.id).version)

        // A full list still hides deleted expenses.
        assertEquals(
            setOf(old.id, edited.id),
            client.get(base) {
                auth(asha)
            }.body<List<Expense>>().map { it.id }.toSet(),
        )
        assertEquals(
            HttpStatusCode.UnprocessableEntity,
            client.get("$base?updatedSince=yesterday") {
                auth(asha)
            }.status,
        )
    }
}
