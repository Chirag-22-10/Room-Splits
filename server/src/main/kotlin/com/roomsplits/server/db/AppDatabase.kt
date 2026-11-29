package com.roomsplits.server.db

import com.roomsplits.server.config.DatabaseConfig
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.flywaydb.core.Flyway
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import javax.sql.DataSource

class AppDatabase(val dataSource: HikariDataSource, val exposed: Database) {
    /** Runs [block] in a transaction on the IO dispatcher so request threads never block on JDBC. */
    suspend fun <T> query(block: JdbcTransaction.() -> T): T =
        withContext(Dispatchers.IO) { transaction(exposed) { block() } }

    fun isHealthy(): Boolean = runCatching {
        dataSource.connection.use { it.isValid(2) }
    }.getOrDefault(false)

    fun close() = dataSource.close()

    companion object {
        fun connect(config: DatabaseConfig): AppDatabase {
            val dataSource = HikariDataSource(
                HikariConfig().apply {
                    jdbcUrl = config.url
                    username = config.user
                    password = config.password
                    maximumPoolSize = config.maxPoolSize
                    isAutoCommit = false
                    transactionIsolation = "TRANSACTION_READ_COMMITTED"
                    poolName = "roomsplits"
                },
            )
            migrate(dataSource)
            return AppDatabase(dataSource, Database.connect(dataSource))
        }

        private fun migrate(dataSource: DataSource) {
            Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()
                .migrate()
        }
    }
}
