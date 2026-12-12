package com.roomsplits.app.domain

import com.roomsplits.app.data.auth.InMemoryTokenStorage
import com.roomsplits.app.data.auth.SessionTokens
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.JvmSqlDriverFactory
import com.roomsplits.app.data.remote.AppConfig
import com.roomsplits.app.data.remote.AuthApi
import com.roomsplits.app.data.remote.ExpenseApi
import com.roomsplits.app.data.remote.GroupApi
import com.roomsplits.app.data.remote.SettlementApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.SettlementRepository
import com.roomsplits.app.data.sync.Outbox
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.balance.Debt
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.model.Settlement
import com.roomsplits.shared.model.User
import com.roomsplits.shared.split.SplitMode
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

class BalancesUseCaseTest {
    private val t = Instant.fromEpochSeconds(0)
    private val group = Group(
        "g1", "Flat", GroupType.HOME, "INR", true, "u1", t, t,
        listOf(Member("m1", "u1", "Asha", joinedAt = t), Member("m2", "u2", "Rahul", joinedAt = t)),
    )
    private val dinner = Expense(
        "e1", "g1", "Dinner", 1000, "INR", LocalDate(2026, 12, 1), SplitMode.EQUAL,
        listOf(Payment("m1", 1000)), listOf(ExpenseSplit("m1", 0, 500), ExpenseSplit("m2", 0, 500)),
        createdBy = "u1", createdAt = t, updatedAt = t,
    )

    private val db = DatabaseProvider(JvmSqlDriverFactory(null))
    private val http =
        createHttpClient(
            MockEngine {
                respondError(HttpStatusCode.ServiceUnavailable)
            },
            AppConfig("https://api.test", false),
        )
    private val groups = GroupRepository(GroupApi(http), db)
    private val expenses = ExpenseRepository(ExpenseApi(http), db, Outbox(db))
    private val settlements = SettlementRepository(SettlementApi(http), db)

    private suspend fun seed() {
        val queries = db.get()
        queries.groupQueries.upsert("g1", 0, 0, AppJson.encodeToString(Group.serializer(), group))
        queries.expenseQueries.upsert(
            "e1",
            "g1",
            "2026-12-01",
            0,
            AppJson.encodeToString(Expense.serializer(), dinner),
            0,
        )
    }

    @Test
    fun groupBalancesUpdateWhenAPaymentIsRecorded() = runTest {
        seed()
        val balances = GetGroupBalances(groups, expenses, settlements)
        assertEquals(listOf(Debt("m2", "m1", 500, "INR")), balances("g1").first().debts)

        settlements.save(
            Settlement(
                "s1", "g1", "m2", "m1", 500, "INR",
                LocalDate(
                    2026,
                    12,
                    2,
                ),
                createdBy = "u2", createdAt = t, updatedAt = t,
            ),
        )
        assertTrue(balances("g1").first().isSettled)
    }

    @Test
    fun overallBalancesAreFromTheSignedInUsersSide() = runTest {
        seed()
        val tokens = SessionTokens(InMemoryTokenStorage())
        tokens.set(AuthTokens("a", "r", Instant.fromEpochSeconds(Long.MAX_VALUE / 2000)))
        val auth = AuthRepository(AuthApi(http), tokens, db)
        auth.updateUser(User("u2", "Rahul", "rahul@example.com", "INR", t))
        auth.restore()

        val friends = GetOverallBalances(groups, expenses, settlements, auth)().first()
        assertEquals("Asha", friends.single().name)
        assertEquals(mapOf("INR" to -500L), friends.single().amounts, "Rahul owes Asha ₹5")
    }
}
