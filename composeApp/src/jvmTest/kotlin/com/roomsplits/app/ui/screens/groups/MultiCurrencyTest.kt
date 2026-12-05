package com.roomsplits.app.ui.screens.groups

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import com.roomsplits.app.data.auth.InMemoryTokenStorage
import com.roomsplits.app.data.auth.SessionTokens
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.JvmSqlDriverFactory
import com.roomsplits.app.data.remote.AppConfig
import com.roomsplits.app.data.remote.AuthApi
import com.roomsplits.app.data.remote.ExpenseApi
import com.roomsplits.app.data.remote.GroupApi
import com.roomsplits.app.data.remote.RatesApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.RatesRepository
import com.roomsplits.app.data.sync.Outbox
import com.roomsplits.app.groupDetailViewModel
import com.roomsplits.app.groupsViewModel
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.model.User
import com.roomsplits.shared.money.ExchangeRates
import com.roomsplits.shared.money.Money
import com.roomsplits.shared.split.SplitMode
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class MultiCurrencyTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val t = Instant.fromEpochSeconds(0)
    private val trip = Group(
        "g1", "Bangkok", GroupType.TRIP, "INR", true, "u1", t, t,
        listOf(Member("m1", "u1", "Asha", joinedAt = t), Member("m2", "u2", "Rahul", joinedAt = t)),
    )

    private fun expense(id: String, amount: Long, currency: String) = Expense(
        id, "g1", id, amount, currency, LocalDate(2026, 12, 1), SplitMode.EQUAL,
        listOf(Payment("m1", amount)),
        listOf(
            ExpenseSplit("m1", 0, amount / 2),
            ExpenseSplit(
                "m2",
                0,
                amount - amount / 2,
            ),
        ),
        createdBy = "u1", createdAt = t, updatedAt = t,
    )

    private var ratesUp = true
    private var rateCalls = 0

    // 1 INR = 0.4 THB.
    private val inrRates get() = ExchangeRates("INR", mapOf("THB" to 0.4), Clock.System.now())

    private suspend fun setup(): Triple<DatabaseProvider, io.ktor.client.HttpClient, AuthRepository> {
        val engine = MockEngine { request ->
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            if (request.url.encodedPath == "/rates" && ratesUp) {
                rateCalls++
                respond(AppJson.encodeToString(ExchangeRates.serializer(), inrRates), HttpStatusCode.OK, json)
            } else {
                respond("""{"code":"internal","message":"x"}""", HttpStatusCode.ServiceUnavailable, json)
            }
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", false))
        val db = DatabaseProvider(JvmSqlDriverFactory(null))
        db.get().groupQueries.upsert("g1", 0, 0, AppJson.encodeToString(Group.serializer(), trip))
        // Asha paid ₹1,000 (half Rahul's) and ฿400 (half Rahul's): Rahul owes ₹500 and ฿200 (≈ ₹500).
        listOf(expense("dinner", 1_000_00, "INR"), expense("hotel", 400_00, "THB")).forEach {
            db.get().expenseQueries.upsert(
                it.id,
                "g1",
                "2026-12-01",
                0,
                AppJson.encodeToString(Expense.serializer(), it),
                0,
            )
        }
        val tokens = SessionTokens(InMemoryTokenStorage())
        tokens.set(AuthTokens("a", "r", Instant.fromEpochSeconds(Long.MAX_VALUE / 2000)))
        val auth = AuthRepository(AuthApi(http), tokens, db)
        auth.updateUser(User("u1", "Asha", "asha@example.com", "INR", t))
        auth.restore()
        return Triple(db, http, auth)
    }

    @Test
    fun theBalancesTabAddsUpCurrenciesApproximately() = runTest {
        val (db, http, auth) = setup()
        val vm =
            groupDetailViewModel(
                "g1",
                GroupRepository(GroupApi(http), db),
                ExpenseRepository(ExpenseApi(http), db, Outbox(db)),
                auth,
                db,
                http,
            )
        val state = vm.state.first { it.approxTotal != null }
        assertEquals(
            mapOf("INR" to 50000L, "THB" to 20000L),
            state.balances.netsFor("m1"),
            "Balances stay per currency",
        )
        assertEquals(1_000_00L, state.approxTotal, "₹500 + ฿200 (₹500) ≈ ₹1,000")
    }

    @Test
    fun homeShowsAnApproximateOverallTotal() = runTest {
        val (db, http, auth) = setup()
        val vm =
            groupsViewModel(
                GroupRepository(GroupApi(http), db),
                ExpenseRepository(ExpenseApi(http), db, Outbox(db)),
                auth,
                db,
                http,
            )
        val state = vm.state.first { it.approxNet != null }
        assertEquals(1_000_00L, state.approxNet)
        assertEquals("INR", state.homeCurrency)
    }

    @Test
    fun ratesAreKeptForOfflineUse() = runTest {
        val (db, http, _) = setup()
        val repo = RatesRepository(RatesApi(http), db)
        val first = repo.rates("INR")
        repo.rates("INR")
        assertEquals(1, rateCalls, "Fresh rates are reused for 12 hours")
        ratesUp = false
        assertEquals(
            first,
            RatesRepository(
                RatesApi(http),
                db,
                clock = object : Clock {
                    override fun now() = Clock.System.now() + kotlin.time.Duration.parse("13h")
                },
            ).rates("INR"),
            "Stale but saved rates beat nothing when offline",
        )
    }

    @Test
    fun approxLineReadsNaturally() = runComposeUiTest {
        setContent { RoomSplitsTheme { ApproxLine(Money(-1_240_00, "INR")) } }
        onNodeWithText("≈ −₹1,240.00 in total at today's rates").assertExists()
    }

    @Test
    fun owedAndOwingInDifferentCurrenciesAreShownApart() = runComposeUiTest {
        setContent {
            RoomSplitsTheme {
                com.roomsplits.app.ui.components.SignedAmounts(
                    mapOf("INR" to 500_00, "THB" to -200_00),
                    owedLabel = "gets back",
                    owesLabel = "owes",
                    settledLabel = "settled up",
                )
            }
        }
        onNodeWithText("gets back").assertExists()
        onNodeWithText("₹500.00").assertExists()
        onNodeWithText("owes").assertExists()
        onNodeWithText("฿200.00").assertExists()
    }
}
