package com.roomsplits.app.data.db

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DatabaseTest {
    private suspend fun database() = DatabaseProvider(JvmSqlDriverFactory(file = null)).get()

    @Test
    fun activeGroupsAreNewestFirstAndSkipArchived() = runTest {
        val db = database()
        db.groupQueries.upsert("old", 1, 0, """{"name":"Old flat"}""")
        db.groupQueries.upsert("new", 2, 0, """{"name":"New flat"}""")
        db.groupQueries.upsert("gone", 3, 1, """{"name":"Archived"}""")

        assertEquals(
            listOf("""{"name":"New flat"}""", """{"name":"Old flat"}"""),
            db.groupQueries.selectActive().awaitAsList(),
        )
    }

    @Test
    fun upsertReplacesAndDeleteRemoves() = runTest {
        val db = database()
        db.expenseQueries.upsert("e1", "g1", "2026-11-01", 1, "v1", 0)
        db.expenseQueries.upsert("e1", "g1", "2026-11-01", 2, "v2", 1)
        assertEquals("v2", db.expenseQueries.selectById("e1").awaitAsOneOrNull()?.json)

        db.expenseQueries.deleteByGroup("g1")
        assertNull(db.expenseQueries.selectById("e1").awaitAsOneOrNull())
    }

    @Test
    fun queriesEmitAsFlows() = runTest {
        val db = database()
        val flow = db.settlementQueries.selectByGroup("g1").asFlow().mapToList(Dispatchers.Unconfined)
        assertEquals(emptyList(), flow.first())

        db.settlementQueries.upsert("s1", "g1", "2026-11-02", 1, "paid")
        assertEquals(listOf("paid"), flow.first())
    }
}
