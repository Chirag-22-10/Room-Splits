package com.roomsplits.server.routes

import com.roomsplits.server.expenses.ExpenseService
import com.roomsplits.server.plugins.AUTH_JWT
import com.roomsplits.server.plugins.userId
import com.roomsplits.shared.api.ExpenseRequest
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route

fun Route.expenseRoutes(expenses: ExpenseService) {
    authenticate(AUTH_JWT) {
        route("/groups/{groupId}/expenses") {
            get { call.respond(expenses.list(call.userId(), call.pathId("groupId"))) }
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
                post("/restore") {
                    call.respond(expenses.restore(call.userId(), call.pathId("groupId"), call.pathId("expenseId")))
                }
            }
        }
    }
}
