package com.roomsplits.app.data.db

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File
import java.util.Properties

/** Pass `null` for an in-memory database (tests). */
class JvmSqlDriverFactory(private val file: File?) : SqlDriverFactory {
    override suspend fun create(): SqlDriver {
        val url = file?.let {
            it.parentFile?.mkdirs()
            "jdbc:sqlite:${it.absolutePath}"
        } ?: JdbcSqliteDriver.IN_MEMORY
        return JdbcSqliteDriver(url, Properties(), RoomSplitsDatabase.Schema.synchronous())
    }

    companion object {
        fun default() = JvmSqlDriverFactory(File(System.getProperty("user.home"), ".roomsplits/$DATABASE_NAME"))
    }
}
