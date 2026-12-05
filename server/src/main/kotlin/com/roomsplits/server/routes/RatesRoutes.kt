package com.roomsplits.server.routes

import com.roomsplits.server.plugins.AUTH_JWT
import com.roomsplits.server.rates.RatesService
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

fun Route.ratesRoutes(rates: RatesService) {
    authenticate(AUTH_JWT) {
        get("/rates") { call.respond(rates.rates(call.request.queryParameters["base"] ?: "INR")) }
    }
}
