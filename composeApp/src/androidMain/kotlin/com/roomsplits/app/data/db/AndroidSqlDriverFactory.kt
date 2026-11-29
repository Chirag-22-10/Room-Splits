package com.roomsplits.app.data.db

import android.content.Context
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

class AndroidSqlDriverFactory(private val context: Context) : SqlDriverFactory {
    override suspend fun create(): SqlDriver =
        AndroidSqliteDriver(RoomSplitsDatabase.Schema.synchronous(), context, DATABASE_NAME)
}
