package com.roomsplits.server.routes

import com.roomsplits.server.db.AppDatabase
import com.roomsplits.shared.AppInfo
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(val status: String, val database: String, val version: String)

fun Route.healthRoutes(database: AppDatabase) {
    get("/health") {
        val dbUp = database.isHealthy()
        call.respond(
            if (dbUp) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable,
            HealthResponse(
                status = if (dbUp) "ok" else "degraded",
                database = if (dbUp) "ok" else "unreachable",
                version = AppInfo.VERSION,
            ),
        )
    }
}
