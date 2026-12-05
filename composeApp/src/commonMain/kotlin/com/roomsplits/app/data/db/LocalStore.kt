package com.roomsplits.app.data.db

import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.roomsplits.shared.api.AppJson
import kotlinx.serialization.KSerializer

/** Typed access to the `meta` key/value table. */
suspend fun <T> DatabaseProvider.readMeta(key: String, serializer: KSerializer<T>): T? =
    get().metaQueries.get(key).awaitAsOneOrNull()?.let {
        runCatching { AppJson.decodeFromString(serializer, it) }.getOrNull()
    }

suspend fun <T> DatabaseProvider.writeMeta(key: String, serializer: KSerializer<T>, value: T) {
    get().metaQueries.put(key, AppJson.encodeToString(serializer, value))
}

/** Wipes every cached table, e.g. when the user logs out. */
suspend fun DatabaseProvider.clearAll() {
    val db = get()
    db.transaction {
        db.userQueries.deleteAll()
        db.groupQueries.deleteAll()
        db.expenseQueries.deleteAll()
        db.settlementQueries.deleteAll()
        db.activityQueries.deleteAll()
        db.metaQueries.deleteAll()
        db.outboxQueries.deleteAll()
    }
}
