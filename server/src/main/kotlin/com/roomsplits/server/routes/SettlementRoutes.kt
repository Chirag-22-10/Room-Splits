package com.roomsplits.server.routes

import com.roomsplits.server.plugins.AUTH_JWT
import com.roomsplits.server.plugins.userId
import com.roomsplits.server.settlements.SettlementService
import com.roomsplits.shared.api.SettlementRequest
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

fun Route.settlementRoutes(settlements: SettlementService) {
    authenticate(AUTH_JWT) {
        route("/groups/{groupId}/settlements") {
            get { call.respond(settlements.list(call.userId(), call.pathId("groupId"))) }
            post {
                val settlement =
                    settlements.create(call.userId(), call.pathId("groupId"), call.receive<SettlementRequest>())
                call.respond(HttpStatusCode.Created, settlement)
            }
            delete("/{settlementId}") {
                settlements.delete(call.userId(), call.pathId("groupId"), call.pathId("settlementId"))
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}
