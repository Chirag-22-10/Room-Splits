package com.roomsplits.app.data.repository

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.JvmSqlDriverFactory
import com.roomsplits.app.data.db.RoomSplitsDatabase
import com.roomsplits.app.data.remote.AppConfig
import com.roomsplits.app.data.remote.ExpenseApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.sync.Outbox
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.result.AppError
import com.roomsplits.shared.result.AppResult
import com.roomsplits.shared.split.SplitInput
import com.roomsplits.shared.split.SplitMode
import com.roomsplits.shared.validation.ExpenseCheck
import com.roomsplits.shared.validation.ExpenseValidation
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.builtins.ListSerializer
import java.io.IOException
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class ExpenseRepositoryTest {
    private val members = setOf("m1", "m2")
    private val serverTime = Instant.fromEpochSeconds(1_000)

    /** A small in-memory stand-in for the expenses API. */
    private inner class FakeServer {
        val expenses = linkedMapOf<String, Expense>()
        val tombstones = linkedMapOf<String, Expense>()
        private var tick = 1_000L
        var online = true
        var reject: HttpStatusCode? = null
        val calls = mutableListOf<String>()

        /** Changes made "on another device", straight on the server's data. */
        fun handleDirectly(change: FakeServer.(MutableMap<String, Expense>) -> Unit) = change(expenses)

        fun handle(request: HttpRequestData, scope: MockRequestHandleScope): HttpResponseData {
            if (!online) throw IOException("offline")
            val path = request.url.encodedPath.removePrefix("/groups/g1/expenses").removePrefix("/")
            val query = request.url.encodedQuery.takeIf { it.isNotEmpty() }?.let { "?$it" }.orEmpty()
            calls += "${request.method.value} ${request.url.encodedPath}$query"
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            reject?.let { status ->
                if (request.method != HttpMethod.Get) {
                    return scope.respond("""{"code":"x","message":"Refused by the server."}""", status, json)
                }
            }
            fun body() = AppJson.decodeFromString(ExpenseRequest.serializer(), (request.body as TextContent).text)
            fun ok(value: Expense, status: HttpStatusCode = HttpStatusCode.OK) =
                scope.respond(AppJson.encodeToString(Expense.serializer(), value), status, json)
            return when (request.method) {
                HttpMethod.Get -> {
                    val since = request.url.parameters["updatedSince"]?.let(Instant::parse)
                    val list = if (since == null) {
                        expenses.values.toList()
                    } else {
                        (expenses.values + tombstones.values).filter { it.updatedAt >= since }
                    }
                    scope.respond(
                        AppJson.encodeToString(ListSerializer(Expense.serializer()), list),
                        HttpStatusCode.OK,
                        json,
                    )
                }

                HttpMethod.Post -> body().let { req -> ok(store(req), HttpStatusCode.Created) }

                HttpMethod.Patch -> if (path in expenses) {
                    ok(store(body()))
                } else {
                    scope.respond("""{"code":"not_found","message":"Gone"}""", HttpStatusCode.NotFound, json)
                }

                HttpMethod.Delete -> if (expenses.remove(path)?.also { gone ->
                        tombstones[path] =
                            gone.copy(
                                deletedAt = Instant.fromEpochSeconds(tick),
                                updatedAt = Instant.fromEpochSeconds(++tick),
                            )
                    } != null
                ) {
                    scope.respond("", HttpStatusCode.NoContent)
                } else {
                    scope.respond("""{"code":"not_found","message":"Gone"}""", HttpStatusCode.NotFound, json)
                }

                else -> error("unexpected ${request.method}")
            }
        }

        private fun store(request: ExpenseRequest): Expense {
            val splits = (ExpenseValidation.check(request, members) as ExpenseCheck.Valid).splits
            return Expense(
                request.id, "g1", request.description.trim(), request.amount, request.currency, request.date,
                request.splitMode, request.payers, splits, request.notes,
                createdBy = "u1", createdAt = serverTime, updatedAt = Instant.fromEpochSeconds(++tick),
            ).also { expenses[it.id] = it }
        }
    }

    private val server = FakeServer()
    private val database = DatabaseProvider(JvmSqlDriverFactory(null))
    private val outbox = Outbox(database)
    private val clock = object : Clock {
        var now = Instant.fromEpochSeconds(1_000_000)

        override fun now() = now
    }
    private val repo = ExpenseRepository(
        ExpenseApi(createHttpClient(MockEngine { server.handle(it, this) }, AppConfig("https://api.test", false))),
        database,
        outbox,
        clock,
    )

    private fun request(id: String = "e1", description: String = "Groceries", amount: Long = 1000) = ExpenseRequest(
        id = id,
        description = description,
        amount = amount,
        currency = "INR",
        date = LocalDate(2026, 12, 5),
        splitMode = SplitMode.EQUAL,
        payers = listOf(Payment("m1", amount)),
        splits = members.map { SplitInput(it) },
    )

    private suspend fun cached() = repo.observeGroupExpenses("g1").first()

    @Test
    fun addingIsConfirmedByTheServer() = runTest {
        val result = repo.add("g1", request(), members, "u1")
        val saved = assertIs<AppResult.Success<LocalExpense>>(result).value
        assertEquals(SyncState.SYNCED, saved.sync)
        assertEquals(serverTime, saved.expense.createdAt, "The server's copy replaces the optimistic one")
        assertEquals(listOf(500L, 500), saved.expense.splits.map { it.amount })
        assertEquals(listOf(saved), cached())
    }

    @Test
    fun addingOfflineKeepsItOnTheDeviceAndRefreshSendsIt() = runTest {
        server.online = false
        val local = assertIs<AppResult.Success<LocalExpense>>(repo.add("g1", request(), members, "u1")).value
        assertEquals(SyncState.LOCAL_ONLY, local.sync)
        assertEquals(listOf(SyncState.LOCAL_ONLY), cached().map { it.sync })

        server.online = true
        assertIs<AppResult.Success<List<Expense>>>(repo.refresh("g1"))
        // The server has never seen it, so the update falls back to a create.
        assertEquals(
            listOf("PATCH /groups/g1/expenses/e1", "POST /groups/g1/expenses", "GET /groups/g1/expenses"),
            server.calls,
        )
        assertEquals(listOf(SyncState.SYNCED), cached().map { it.sync })
    }

    @Test
    fun refusedAddsAreRolledBack() = runTest {
        server.reject = HttpStatusCode.UnprocessableEntity
        val result = repo.add("g1", request(), members, "u1")
        assertEquals("Refused by the server.", assertIs<AppResult.Failure>(result).error.message)
        assertTrue(cached().isEmpty())
    }

    @Test
    fun invalidExpensesNeverReachTheServer() = runTest {
        val bad = request().copy(payers = listOf(Payment("m1", 400)))
        val error = assertIs<AppError.Validation>(assertIs<AppResult.Failure>(repo.add("g1", bad, members, "u1")).error)
        assertEquals("₹6.00 of the total still needs a payer.", error.fields["payers"])
        assertTrue(server.calls.isEmpty())
        assertTrue(cached().isEmpty())
    }

    @Test
    fun refusedEditsRestoreThePreviousVersion() = runTest {
        val original = (repo.add("g1", request(), members, "u1") as AppResult.Success).value
        server.reject = HttpStatusCode.Forbidden
        val result = repo.update(original, request(description = "Changed"), members)
        assertIs<AppResult.Failure>(result)
        assertEquals("Groceries", repo.get("e1")?.expense?.description)

        server.reject = null
        val edited =
            assertIs<AppResult.Success<LocalExpense>>(
                repo.update(original, request(description = "Changed", amount = 600), members),
            )
        assertEquals("Changed", edited.value.expense.description)
        assertEquals(listOf(300L, 300), repo.get("e1")!!.expense.splits.map { it.amount })
    }

    @Test
    fun deleteRemovesAndComesBackIfRefused() = runTest {
        val saved = (repo.add("g1", request(), members, "u1") as AppResult.Success).value
        server.reject = HttpStatusCode.InternalServerError
        assertIs<AppResult.Failure>(repo.delete(saved))
        assertEquals(saved, repo.get("e1"))

        server.reject = null
        assertEquals(saved.expense, assertIs<AppResult.Success<Expense>>(repo.delete(saved)).value)
        assertNull(repo.get("e1"))
        assertTrue(server.expenses.isEmpty())
    }

    @Test
    fun refreshDropsExpensesDeletedElsewhereButKeepsLocalChanges() = runTest {
        repo.add("g1", request(id = "e1"), members, "u1")
        repo.add("g1", request(id = "e2", description = "Rent"), members, "u1")
        server.expenses.remove("e1") // deleted on another phone
        server.online = false
        repo.add("g1", request(id = "e3", description = "Offline"), members, "u1")
        server.online = true
        server.reject = HttpStatusCode.ServiceUnavailable // sending e3 fails this time, the list still loads

        repo.refresh("g1")
        assertEquals(setOf("e2", "e3"), cached().map { it.expense.id }.toSet())
        assertEquals(SyncState.LOCAL_ONLY, repo.get("e3")?.sync)
    }

    @Test
    fun upgradingAnOldDatabaseKeepsCachedExpenses() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        // The version 1 table, as installed by earlier builds.
        driver.execute(
            null,
            "CREATE TABLE expense_entity (id TEXT NOT NULL PRIMARY KEY, group_id TEXT NOT NULL, date TEXT NOT NULL, " +
                "updated_at INTEGER NOT NULL, json TEXT NOT NULL)",
            0,
        )
        driver.execute(null, "INSERT INTO expense_entity VALUES ('e1', 'g1', '2026-12-05', 1, '{}')", 0)
        RoomSplitsDatabase.Schema.synchronous().migrate(driver, 1, RoomSplitsDatabase.Schema.version)
        val state = driver.executeQuery(
            null,
            "SELECT sync_state FROM expense_entity WHERE id = 'e1'",
            { cursor -> QueryResult.Value(cursor.next().value.let { cursor.getLong(0) }) },
            0,
        ).value
        assertEquals(0L, state)
        assertEquals(3L, RoomSplitsDatabase.Schema.version)
        // Version 3 added the outbox.
        driver.execute(
            null,
            "INSERT INTO outbox_entity(kind, entity_id, group_id, payload) VALUES ('k', 'e', 'g', '{}')",
            0,
        )
    }

    // Offline-first sync (#44)

    @Test
    fun offlineChangesWaitInTheOutboxAndRetryWithBackoff() = runTest {
        server.online = false
        repo.add("g1", request(), members, "u1")
        assertEquals(1L, outbox.pendingCount())

        val first = repo.flushOutbox()
        assertEquals(FlushResult.Waiting(clock.now + 5.seconds), first, "First retry after 5 s")
        assertEquals(first, repo.flushOutbox(), "Not due yet: nothing is sent")
        clock.now += 5.seconds
        assertEquals(FlushResult.Waiting(clock.now + 10.seconds), repo.flushOutbox(), "Then 10 s")

        server.online = true
        clock.now += 10.seconds
        assertEquals(FlushResult.Done, repo.flushOutbox())
        assertEquals(0L, outbox.pendingCount())
        assertEquals(SyncState.SYNCED, repo.get("e1")?.sync)
        assertTrue("e1" in server.expenses, "Added offline, now on the server for other devices")
    }

    @Test
    fun backoffGrowsAndIsCapped() {
        assertEquals(listOf(5, 10, 20, 40, 80, 120, 120), (1..7).map { Outbox.backoff(it).inWholeSeconds.toInt() })
    }

    @Test
    fun severalOfflineEditsAreSentOnce() = runTest {
        val original = (repo.add("g1", request(), members, "u1") as AppResult.Success).value
        server.online = false
        repo.update(original, request(description = "First edit"), members)
        repo.update(repo.get("e1")!!, request(description = "Second edit", amount = 600), members)
        assertEquals(1L, outbox.pendingCount(), "Edits to one expense collapse into the latest")

        server.online = true
        server.calls.clear()
        repo.flushOutbox()
        assertEquals(listOf("PATCH /groups/g1/expenses/e1"), server.calls)
        assertEquals("Second edit", server.expenses.getValue("e1").description)
    }

    @Test
    fun offlineDeletesStayDeletedAndAreSentLater() = runTest {
        val saved = (repo.add("g1", request(), members, "u1") as AppResult.Success).value
        server.online = false
        assertIs<AppResult.Success<Expense>>(repo.delete(saved), "Deleting offline still works")
        assertNull(repo.get("e1"))
        assertTrue("e1" in server.expenses)

        server.online = true
        repo.flushOutbox()
        assertTrue("e1" !in server.expenses)
        assertEquals(0L, outbox.pendingCount())
    }

    @Test
    fun deletingSomethingAddedOfflineNeverSendsTheAdd() = runTest {
        server.online = false
        val local = (repo.add("g1", request(), members, "u1") as AppResult.Success).value
        repo.delete(local)
        server.online = true
        server.calls.clear()
        repo.flushOutbox()
        // Only the delete goes out (in case an earlier attempt reached the server); a 404 is fine.
        assertEquals(listOf("DELETE /groups/g1/expenses/e1"), server.calls)
        assertTrue(server.expenses.isEmpty())
    }

    @Test
    fun refusedChangesAreDroppedInsteadOfRetriedForever() = runTest {
        server.online = false
        repo.add("g1", request(), members, "u1")
        server.online = true
        server.reject = HttpStatusCode.Forbidden
        assertEquals(FlushResult.Done, repo.flushOutbox())
        assertEquals(0L, outbox.pendingCount())
        assertNull(repo.get("e1"))
    }

    @Test
    fun laterRefreshesOnlyFetchWhatChangedIncludingDeletions() = runTest {
        repo.add("g1", request(id = "e1"), members, "u1")
        repo.add("g1", request(id = "e2", description = "Rent"), members, "u1")
        repo.refresh("g1") // first time: full list
        server.calls.clear()

        // Another phone deletes e1 and edits e2.
        server.handleDirectly { expenses ->
            expenses.remove("e1")?.let {
                tombstones["e1"] =
                    it.copy(deletedAt = it.updatedAt, updatedAt = Instant.fromEpochSeconds(5_000))
            }
            expenses["e2"] =
                expenses.getValue("e2").copy(description = "Rent (Dec)", updatedAt = Instant.fromEpochSeconds(5_001))
        }
        repo.refresh("g1")
        assertTrue(server.calls.single().startsWith("GET /groups/g1/expenses?updatedSince="), server.calls.toString())
        assertEquals(listOf("e2"), cached().map { it.expense.id })
        assertEquals("Rent (Dec)", repo.get("e2")?.expense?.description)
    }

    @Test
    fun unsentLocalChangesWinOverTheServerCopy() = runTest {
        val saved = (repo.add("g1", request(), members, "u1") as AppResult.Success).value
        repo.refresh("g1")
        server.online = false
        repo.update(saved, request(description = "Mine"), members)
        // The server copy changed too, but our edit hasn't been sent yet: we keep showing ours.
        server.handleDirectly {
            it["e1"] =
                it.getValue("e1").copy(description = "Theirs", updatedAt = Instant.fromEpochSeconds(9_000))
        }
        server.online = true
        server.reject = HttpStatusCode.ServiceUnavailable // sending fails, the list still loads
        repo.refresh("g1")
        assertEquals("Mine", repo.get("e1")?.expense?.description)
        // Once it's sent, last write wins: ours.
        server.reject = null
        clock.now += 10.seconds
        repo.flushOutbox()
        assertEquals("Mine", server.expenses.getValue("e1").description)
    }

    @Test
    fun changesSavedOfflineByOlderVersionsAreAdopted() = runTest {
        server.online = false
        repo.add("g1", request(), members, "u1")
        database.get().outboxQueries.deleteAll() // as if saved before the outbox existed
        server.online = true
        repo.flushOutbox()
        assertTrue("e1" in server.expenses)
        assertEquals(SyncState.SYNCED, repo.get("e1")?.sync)
    }
}
