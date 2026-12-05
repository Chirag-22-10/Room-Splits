package com.roomsplits.server

import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.split.SplitInput
import com.roomsplits.shared.split.SplitMode
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.datetime.LocalDate
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class SummaryPdfTest {
    @Test
    fun thePdfListsBalancesSettlementsAndExpenses() = serverTest { client ->
        val asha = client.signup()
        client.signup(name = "Zoë", email = "zoe@example.com")
        val created = client.post("/groups") {
            auth(asha)
            json(CreateGroupRequest(Uuid.random().toString(), "Flat 4B", GroupType.HOME, "INR"))
        }.body<Group>()
        val group = client.post("/groups/${created.id}/members") {
            auth(asha)
            json(AddMemberRequest(email = "zoe@example.com"))
        }.body<Group>()
        val (me, zoe) = group.members.map { it.id }
        fun expense(description: String, amount: Long, currency: String) = ExpenseRequest(
            Uuid.random().toString(),
            description,
            amount,
            currency,
            LocalDate(2026, 12, 1),
            SplitMode.EQUAL,
            listOf(Payment(me, amount)),
            listOf(SplitInput(me), SplitInput(zoe)),
        )
        client.post("/groups/${group.id}/expenses") {
            auth(asha)
            json(expense("Rent for December", 30_000_00, "INR"))
        }
        client.post("/groups/${group.id}/expenses") {
            auth(asha)
            json(expense("Hotel in Bangkok", 4_000_00, "THB"))
        }
        // Enough rows to need a second page.
        repeat(60) {
            client.post("/groups/${group.id}/expenses") {
                auth(asha)
                json(expense("Groceries $it", 100_00, "INR"))
            }
        }

        val response = client.get("/groups/${group.id}/summary.pdf") { auth(asha) }
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("application/pdf", response.headers[HttpHeaders.ContentType])
        val bytes = response.readRawBytes()
        assertTrue(bytes.decodeToString(0, 5) == "%PDF-")

        Loader.loadPDF(bytes).use { pdf ->
            assertTrue(pdf.numberOfPages >= 2, "Long lists continue on more pages")
            val text = PDFTextStripper().getText(pdf)
            listOf(
                "Flat 4B",
                "Balances",
                "Zoë",
                "To settle up",
                "Zoë pays Asha Mehta",
                "Rent for December",
                "₹30,000.00",
                "Total spent in INR",
            ).forEach {
                assertTrue(it in text, "PDF mentions \"$it\"")
            }
            // The font has no baht sign, so the code is used instead.
            assertTrue("THB 4,000.00" in text, "Currencies the font can't draw fall back to their code")
            assertTrue("page 1 of ${pdf.numberOfPages}" in text)
        }
    }

    @Test
    fun summariesArePrivate() = serverTest { client ->
        val asha = client.signup()
        val group = client.post("/groups") {
            auth(asha)
            json(CreateGroupRequest(Uuid.random().toString(), "Flat", GroupType.HOME, "INR"))
        }.body<Group>()
        val outsider = client.signup(name = "Vik", email = "vik@example.com")
        assertEquals(HttpStatusCode.NotFound, client.get("/groups/${group.id}/summary.pdf") { auth(outsider) }.status)
        assertEquals(
            HttpStatusCode.OK,
            client.get("/groups/${group.id}/summary.pdf") {
                auth(asha)
            }.status,
            "An empty group still has a summary",
        )
    }

    @Test
    fun eachCurrencyKeepsItsOwnDirection() {
        val t = kotlin.time.Instant.fromEpochSeconds(0)
        val group = Group(
            "g", "Trip", GroupType.TRIP, "INR", true, "u1", t, t,
            listOf(
                com.roomsplits.shared.model.Member("a", "u1", "Asha", joinedAt = t),
                com.roomsplits.shared.model.Member("z", "u2", "Zoe", joinedAt = t),
            ),
        )
        fun expense(id: String, payer: String, amount: Long, currency: String) = com.roomsplits.shared.model.Expense(
            id, "g", id, amount, currency, LocalDate(2026, 12, 1), SplitMode.EQUAL, listOf(Payment(payer, amount)),
            listOf(
                com.roomsplits.shared.model.ExpenseSplit("a", 0, amount / 2),
                com.roomsplits.shared.model.ExpenseSplit(
                    "z",
                    0,
                    amount / 2,
                ),
            ),
            createdBy = "u1", createdAt = t, updatedAt = t,
        )
        // Asha paid in rupees, Zoe in baht: Asha gets back rupees but owes baht.
        val expenses = listOf(expense("dinner", "a", 1_000_00, "INR"), expense("hotel", "z", 400_00, "THB"))
        val balances = com.roomsplits.shared.balance.BalanceCalculator.forGroup(expenses, emptyList())
        val pdf = com.roomsplits.server.export.SummaryPdf.render(
            group,
            expenses,
            emptyList(),
            balances,
            LocalDate(2026, 12, 5),
        )
        val text = Loader.loadPDF(pdf).use { PDFTextStripper().getText(it) }
        assertTrue("gets back ₹500.00 · owes THB 200.00" in text, text)
    }
}
