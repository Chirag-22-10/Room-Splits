package com.roomsplits.app.data.db

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver

class IosSqlDriverFactory : SqlDriverFactory {
    override suspend fun create(): SqlDriver =
        NativeSqliteDriver(RoomSplitsDatabase.Schema.synchronous(), DATABASE_NAME)
}
