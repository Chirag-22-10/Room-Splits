package com.roomsplits.server.routes

import com.roomsplits.server.expenses.ExpenseService
import com.roomsplits.server.export.SummaryPdf
import com.roomsplits.server.groups.GroupService
import com.roomsplits.server.plugins.AUTH_JWT
import com.roomsplits.server.plugins.userId
import com.roomsplits.server.settlements.SettlementService
import com.roomsplits.shared.balance.GroupLedger
import com.roomsplits.shared.balance.balances
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.server.auth.authenticate
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/** A printable PDF summary of a group, for members only. */
fun Route.summaryRoutes(groups: GroupService, expenses: ExpenseService, settlements: SettlementService, clock: Clock) {
    authenticate(AUTH_JWT) {
        get("/groups/{groupId}/summary.pdf") {
            val userId = call.userId()
            val groupId = call.pathId("groupId")
            val group = groups.get(userId, groupId)
            val groupExpenses = expenses.list(userId, groupId)
            val payments = settlements.list(userId, groupId)
            val balances = GroupLedger(group, groupExpenses, payments).balances()
            val pdf = withContext(Dispatchers.Default) {
                SummaryPdf.render(group, groupExpenses, payments, balances, clock.todayIn(TimeZone.UTC))
            }
            call.response.header(
                HttpHeaders.ContentDisposition,
                ContentDisposition.Attachment.withParameter(
                    ContentDisposition.Parameters.FileName,
                    "summary.pdf",
                ).toString(),
            )
            call.response.header(HttpHeaders.CacheControl, "private, no-store")
            call.respondBytes(pdf, ContentType.Application.Pdf)
        }
    }
}
