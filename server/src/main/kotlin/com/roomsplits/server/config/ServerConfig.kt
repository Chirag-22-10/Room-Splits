package com.roomsplits.server.config

import com.roomsplits.shared.AppInfo

data class DatabaseConfig(
    val url: String,
    val user: String,
    val password: String,
    val maxPoolSize: Int = 10,
)

data class ServerConfig(
    val port: Int,
    val database: DatabaseConfig,
    /** Hosts (with port) allowed to call the API from a browser, e.g. the Web dev server. */
    val corsHosts: List<String>,
) {
    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()): ServerConfig = ServerConfig(
            port = env["PORT"]?.toInt() ?: AppInfo.SERVER_PORT,
            database = DatabaseConfig(
                url = env["DATABASE_URL"] ?: "jdbc:postgresql://localhost:5432/roomsplits",
                user = env["DATABASE_USER"] ?: "roomsplits",
                password = env["DATABASE_PASSWORD"] ?: "roomsplits",
                maxPoolSize = env["DATABASE_POOL_SIZE"]?.toInt() ?: 10,
            ),
            corsHosts = (env["CORS_ALLOWED_HOSTS"] ?: "localhost:3000,127.0.0.1:3000")
                .split(',').map(String::trim).filter(String::isNotEmpty),
        )
    }
}
