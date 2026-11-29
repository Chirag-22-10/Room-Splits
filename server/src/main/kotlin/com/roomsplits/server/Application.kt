package com.roomsplits.server

import com.roomsplits.server.config.ServerConfig
import com.roomsplits.server.db.AppDatabase
import com.roomsplits.server.plugins.configureErrors
import com.roomsplits.server.plugins.configureHttp
import com.roomsplits.server.routes.healthRoutes
import com.roomsplits.shared.AppInfo
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing

fun main() {
    val config = ServerConfig.fromEnv()
    embeddedServer(Netty, port = config.port, host = "0.0.0.0") { module(config) }
        .start(wait = true)
}

fun Application.module(config: ServerConfig) {
    val database = AppDatabase.connect(config.database)
    monitor.subscribe(ApplicationStopped) { database.close() }

    configureHttp(config)
    configureErrors()

    routing {
        get("/") { call.respondText("${AppInfo.NAME} API ${AppInfo.VERSION}") }
        healthRoutes(database)
    }
}
