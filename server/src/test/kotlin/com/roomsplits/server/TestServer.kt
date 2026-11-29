package com.roomsplits.server

import com.roomsplits.server.config.DatabaseConfig
import com.roomsplits.server.config.ServerConfig
import com.roomsplits.shared.api.AppJson
import io.ktor.client.HttpClient
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlin.uuid.Uuid

/** Fresh in-memory H2 (PostgreSQL mode) per test, migrated by Flyway exactly like production. */
fun testConfig() = ServerConfig(
    port = 0,
    database = DatabaseConfig(
        url = "jdbc:h2:mem:${Uuid.random()};MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;" +
            "DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        user = "sa",
        password = "",
        maxPoolSize = 4,
    ),
    corsHosts = listOf("localhost:3000"),
)

fun serverTest(block: suspend ApplicationTestBuilder.(client: HttpClient) -> Unit) = testApplication {
    application { module(testConfig()) }
    val client = createClient { install(ContentNegotiation) { json(AppJson) } }
    block(client)
}
