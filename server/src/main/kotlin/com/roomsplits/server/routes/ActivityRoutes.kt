package com.roomsplits.server.routes

import com.roomsplits.server.activity.ActivityService
import com.roomsplits.server.plugins.AUTH_JWT
import com.roomsplits.server.plugins.userId
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

fun Route.activityRoutes(activity: ActivityService) {
    authenticate(AUTH_JWT) {
        get("/activity") {
            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: DEFAULT_PAGE
            call.respond(activity.page(call.userId(), call.request.queryParameters["before"], limit))
        }
    }
}

private const val DEFAULT_PAGE = 30
