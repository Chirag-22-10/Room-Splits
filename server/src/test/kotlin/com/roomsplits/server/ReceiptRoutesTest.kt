package com.roomsplits.server

import com.roomsplits.shared.api.ApiErrorBody
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.ExpenseRequest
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
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid

class ReceiptRoutesTest {
    private val jpeg =
        byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(2048) { it.toByte() }
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(64)

    private class Setup(val asha: AuthResponse, val group: Group, val expense: Expense) {
        val path get() = "/groups/${group.id}/expenses/${expense.id}/receipt"
    }

    private suspend fun HttpClient.setup(): Setup {
        val asha = signup()
        val group = post("/groups") {
            auth(asha)
            json(CreateGroupRequest(Uuid.random().toString(), "Flat", GroupType.HOME, "INR"))
        }.body<Group>()
        val me = group.members.single().id
        val expense = post("/groups/${group.id}/expenses") {
            auth(asha)
            json(
                ExpenseRequest(
                    Uuid.random().toString(),
                    "Dinner",
                    1000,
                    "INR",
                    LocalDate(2026, 12, 5),
                    SplitMode.EQUAL,
                    listOf(Payment(me, 1000)),
                    listOf(SplitInput(me)),
                ),
            )
        }.body<Expense>()
        return Setup(asha, group, expense)
    }

    private suspend fun HttpClient.upload(setup: Setup, bytes: ByteArray, session: AuthResponse = setup.asha) =
        put(setup.path) {
            auth(session)
            contentType(ContentType.Image.JPEG)
            setBody(bytes)
        }

    @Test
    fun uploadedReceiptsCanBeDownloadedByMembers() = serverTest { client ->
        val s = client.setup()
        val response = client.upload(s, jpeg)
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("image/jpeg", response.body<Expense>().receipt?.contentType)

        val download = client.get(s.path) { auth(s.asha) }
        assertEquals(HttpStatusCode.OK, download.status)
        assertEquals("image/jpeg", download.headers[HttpHeaders.ContentType])
        assertEquals("private, max-age=86400", download.headers[HttpHeaders.CacheControl])
        assertContentEquals(jpeg, download.readRawBytes())

        // The expense list says there's a receipt, so other devices know to show it.
        val listed = client.get("/groups/${s.group.id}/expenses") { auth(s.asha) }.body<List<Expense>>().single()
        assertNotNull(listed.receipt)
    }

    @Test
    fun replacingKeepsTheNewTypeFromTheContent() = serverTest { client ->
        val s = client.setup()
        client.upload(s, jpeg)
        // Labelled as JPEG but actually PNG: the content decides.
        assertEquals("image/png", client.upload(s, png).body<Expense>().receipt?.contentType)
        assertContentEquals(png, client.get(s.path) { auth(s.asha) }.readRawBytes())
    }

    @Test
    fun onlyImagesUnderTheLimitAreAccepted() = serverTest { client ->
        val s = client.setup()
        val text = client.upload(s, "<script>alert(1)</script>".encodeToByteArray())
        assertEquals(HttpStatusCode.UnprocessableEntity, text.status)
        assertEquals("That file isn't a JPEG, PNG or WebP image.", text.body<ApiErrorBody>().message)

        val huge = client.upload(s, jpeg.copyOf(5 * 1024 * 1024 + 1))
        assertEquals(HttpStatusCode.UnprocessableEntity, huge.status)
        assertEquals("Receipts must be under 5 MB.", huge.body<ApiErrorBody>().message)

        assertEquals(HttpStatusCode.NotFound, client.get(s.path) { auth(s.asha) }.status)
    }

    @Test
    fun receiptsArePrivateToTheGroup() = serverTest { client ->
        val s = client.setup()
        client.upload(s, jpeg)
        val outsider = client.signup(name = "Vik", email = "vik@example.com")
        assertEquals(HttpStatusCode.NotFound, client.get(s.path) { auth(outsider) }.status)
        assertEquals(HttpStatusCode.NotFound, client.upload(s, png, session = outsider).status)
        assertEquals(HttpStatusCode.NotFound, client.delete(s.path) { auth(outsider) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get(s.path).status)
    }

    @Test
    fun removingDeletesTheImage() = serverTest { client ->
        val s = client.setup()
        client.upload(s, jpeg)
        val removed = client.delete(s.path) { auth(s.asha) }
        assertEquals(HttpStatusCode.OK, removed.status)
        assertNull(removed.body<Expense>().receipt)
        assertEquals(HttpStatusCode.NotFound, client.get(s.path) { auth(s.asha) }.status)
    }
}
