package com.roomsplits.app.data.db

import app.cash.sqldelight.db.SqlDriver
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

fun interface SqlDriverFactory {
    suspend fun create(): SqlDriver
}

/** Opens the database lazily; creation is suspendable because the Web driver is asynchronous. */
class DatabaseProvider(private val factory: SqlDriverFactory) {
    private val mutex = Mutex()
    private var database: RoomSplitsDatabase? = null

    suspend fun get(): RoomSplitsDatabase =
        database ?: mutex.withLock {
            database ?: RoomSplitsDatabase(factory.create()).also { database = it }
        }
}

internal const val DATABASE_NAME = "roomsplits.db"
