package com.roomsplits.server

import com.roomsplits.server.activity.ActivityService
import com.roomsplits.server.auth.AuthService
import com.roomsplits.server.auth.PasswordHasher
import com.roomsplits.server.auth.TokenService
import com.roomsplits.server.config.ServerConfig
import com.roomsplits.server.db.AppDatabase
import com.roomsplits.server.expenses.ExpenseService
import com.roomsplits.server.expenses.ReceiptStore
import com.roomsplits.server.groups.FriendService
import com.roomsplits.server.groups.GroupService
import com.roomsplits.server.groups.InviteService
import com.roomsplits.server.plugins.configureErrors
import com.roomsplits.server.plugins.configureHttp
import com.roomsplits.server.plugins.configureSecurity
import com.roomsplits.server.rates.HttpRateProvider
import com.roomsplits.server.rates.RateProvider
import com.roomsplits.server.rates.RatesService
import com.roomsplits.server.routes.activityRoutes
import com.roomsplits.server.routes.authRoutes
import com.roomsplits.server.routes.expenseRoutes
import com.roomsplits.server.routes.groupRoutes
import com.roomsplits.server.routes.healthRoutes
import com.roomsplits.server.routes.meRoutes
import com.roomsplits.server.routes.ratesRoutes
import com.roomsplits.server.routes.settlementRoutes
import com.roomsplits.server.routes.summaryRoutes
import com.roomsplits.server.settlements.SettlementService
import com.roomsplits.server.users.UserRepository
import com.roomsplits.shared.AppInfo
import com.roomsplits.shared.api.AppJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.log
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import java.nio.file.Path
import java.util.TimeZone
import kotlin.time.Clock

fun main() {
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    val config = ServerConfig.fromEnv()
    embeddedServer(Netty, port = config.port, host = "0.0.0.0") { module(config) }
        .start(wait = true)
}

fun Application.module(config: ServerConfig, clock: Clock = Clock.System, rateProvider: RateProvider? = null) {
    if (config.jwt.generated) {
        log.warn("JWT_SECRET is not set: using a random secret, so sessions end when the server restarts.")
    }
    val database = AppDatabase.connect(config.database)
    monitor.subscribe(ApplicationStopped) { database.close() }

    val users = UserRepository(database, clock)
    val tokens = TokenService(database, config.jwt, clock)
    val auth = AuthService(users, tokens, PasswordHasher(config.bcryptCost))
    val groups = GroupService(database, clock)
    val invites = InviteService(database, groups, clock, config.appBaseUrl)
    val settlements = SettlementService(database, groups, clock)
    val expenses = ExpenseService(database, groups, clock, ReceiptStore(Path.of(config.receiptsDir)))

    configureHttp(config)
    configureErrors()
    configureSecurity(config, tokens)

    routing {
        get("/") { call.respondText("${AppInfo.NAME} API ${AppInfo.VERSION}") }
        healthRoutes(database)
        authRoutes(auth)
        meRoutes(users)
        groupRoutes(groups, invites, FriendService(database, groups, clock))
        expenseRoutes(expenses)
        settlementRoutes(settlements)
        summaryRoutes(groups, expenses, settlements, clock)
        activityRoutes(ActivityService(database))
        ratesRoutes(RatesService(rateProvider ?: httpRateProvider(config), clock))
    }
}

private fun Application.httpRateProvider(config: ServerConfig): RateProvider {
    val http = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(AppJson) }
        install(HttpTimeout) { requestTimeoutMillis = 10_000 }
    }
    monitor.subscribe(ApplicationStopped) { http.close() }
    return HttpRateProvider(http, config.ratesUrl)
}
