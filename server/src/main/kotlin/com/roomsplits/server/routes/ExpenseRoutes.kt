package com.roomsplits.server.routes

import com.roomsplits.server.expenses.ExpenseService
import com.roomsplits.server.plugins.AUTH_JWT
import com.roomsplits.server.plugins.ValidationException
import com.roomsplits.server.plugins.userId
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.Receipts
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlin.time.Instant

fun Route.expenseRoutes(expenses: ExpenseService) {
    authenticate(AUTH_JWT) {
        route("/groups/{groupId}/expenses") {
            get {
                val since = call.request.queryParameters["updatedSince"]?.let {
                    runCatching { Instant.parse(it) }.getOrNull()
                        ?: throw ValidationException("updatedSince must be an ISO-8601 time.")
                }
                call.respond(expenses.list(call.userId(), call.pathId("groupId"), since))
            }
            post {
                val expense = expenses.create(call.userId(), call.pathId("groupId"), call.receive<ExpenseRequest>())
                call.respond(HttpStatusCode.Created, expense)
            }
            route("/{expenseId}") {
                get { call.respond(expenses.get(call.userId(), call.pathId("groupId"), call.pathId("expenseId"))) }
                patch {
                    val request = call.receive<ExpenseRequest>()
                    call.respond(
                        expenses.update(call.userId(), call.pathId("groupId"), call.pathId("expenseId"), request),
                    )
                }
                delete {
                    expenses.delete(call.userId(), call.pathId("groupId"), call.pathId("expenseId"))
                    call.respond(HttpStatusCode.NoContent)
                }
                route("/receipt") {
                    put {
                        // Read at most one byte past the limit, so oversized uploads are refused without buffering them.
                        val bytes = call.receiveChannel().readRemaining(Receipts.MAX_BYTES + 1L).readByteArray()
                        call.respond(
                            expenses.attachReceipt(
                                call.userId(),
                                call.pathId("groupId"),
                                call.pathId("expenseId"),
                                bytes,
                            ),
                        )
                    }
                    get {
                        val (bytes, type) = expenses.receipt(
                            call.userId(),
                            call.pathId("groupId"),
                            call.pathId("expenseId"),
                        )
                        // Private: receipts are only for group members, so no shared caches.
                        call.response.header(HttpHeaders.CacheControl, "private, max-age=86400")
                        call.respondBytes(bytes, ContentType.parse(type))
                    }
                    delete {
                        call.respond(
                            expenses.removeReceipt(call.userId(), call.pathId("groupId"), call.pathId("expenseId")),
                        )
                    }
                }
                post("/restore") {
                    call.respond(expenses.restore(call.userId(), call.pathId("groupId"), call.pathId("expenseId")))
                }
            }
        }
    }
}
