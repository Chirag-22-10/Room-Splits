package com.roomsplits.app.ui.screens.settle

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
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
import com.roomsplits.app.domain.GetGroupBalances
import com.roomsplits.app.ui.screens.groups.GroupDetailContent
import com.roomsplits.app.ui.screens.groups.GroupDetailIntent
import com.roomsplits.app.ui.screens.groups.GroupDetailState
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.api.SettlementRequest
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
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class SettleUpTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val t = Instant.fromEpochSeconds(0)
    private val group = Group(
        "g1", "Flat 4B", GroupType.HOME, "INR", true, "u1", t, t,
        listOf(Member("m1", "u1", "Asha", joinedAt = t), Member("m2", "u2", "Rahul", joinedAt = t)),
    )

    /** Asha paid ₹600 for both: Rahul owes her ₹300. */
    private val dinner = Expense(
        "e1", "g1", "Dinner", 60000, "INR", LocalDate(2026, 12, 1), SplitMode.EQUAL,
        listOf(Payment("m1", 60000)), listOf(ExpenseSplit("m1", 0, 30000), ExpenseSplit("m2", 0, 30000)),
        createdBy = "u1", createdAt = t, updatedAt = t,
    )
    private var online = true
    private val recorded = mutableListOf<SettlementRequest>()

    private class Fixture(val vm: SettleUpViewModel, val balances: GetGroupBalances)

    private suspend fun fixture(prefill: SettleUpPrefill = SettleUpPrefill(), me: String = "u2"): Fixture {
        val engine = MockEngine { request ->
            if (!online) throw IOException("offline")
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            if (request.method == HttpMethod.Post && request.url.encodedPath.endsWith("/settlements")) {
                val body = AppJson.decodeFromString(SettlementRequest.serializer(), (request.body as TextContent).text)
                recorded += body
                val settlement = Settlement(
                    body.id, "g1", body.fromMemberId, body.toMemberId, body.amount, body.currency, body.date,
                    body.note, body.method, createdBy = me, createdAt = t, updatedAt = t,
                )
                respond(AppJson.encodeToString(Settlement.serializer(), settlement), HttpStatusCode.Created, json)
            } else {
                respond("""{"code":"internal","message":"unused"}""", HttpStatusCode.InternalServerError, json)
            }
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", false))
        val db = DatabaseProvider(JvmSqlDriverFactory(null))
        db.get().groupQueries.upsert("g1", 0, 0, AppJson.encodeToString(Group.serializer(), group))
        db.get().expenseQueries.upsert(
            "e1",
            "g1",
            "2026-12-01",
            0,
            AppJson.encodeToString(Expense.serializer(), dinner),
            0,
        )
        val tokens = SessionTokens(InMemoryTokenStorage())
        tokens.set(AuthTokens("a", "r", Instant.fromEpochSeconds(Long.MAX_VALUE / 2000)))
        val auth = AuthRepository(AuthApi(http), tokens, db)
        auth.updateUser(User(me, "Me", "me@example.com", "INR", t))
        auth.restore()
        val groups = GroupRepository(GroupApi(http), db)
        val expenses = ExpenseRepository(ExpenseApi(http), db, Outbox(db))
        val settlements = SettlementRepository(SettlementApi(http), db)
        val balances = GetGroupBalances(groups, expenses, settlements)
        val vm =
            SettleUpViewModel("g1", prefill, groups, settlements, balances, auth, initialDate = LocalDate(2026, 12, 5))
        vm.state.first { it.group != null }
        return Fixture(vm, balances)
    }

    @Test
    fun aSuggestedPaymentIsPrefilledAndClearsTheDebt() = runTest {
        val f = fixture(SettleUpPrefill("m2", "m1", 30000, "INR"))
        val state = f.vm.state.value
        assertEquals("m2", state.from)
        assertEquals("m1", state.to)
        assertEquals("300", state.amountText)
        assertEquals(30000L, state.outstanding)

        f.vm.onIntent(SettleUpIntent.MethodChanged("UPI"))
        f.vm.onIntent(SettleUpIntent.NoteChanged("December"))
        f.vm.onIntent(SettleUpIntent.Save)
        assertEquals(SettleUpEffect.Recorded("Payment of ₹300.00 recorded"), f.vm.effects.first())
        val sent = recorded.single()
        assertEquals(LocalDate(2026, 12, 5), sent.date)
        assertEquals("UPI", sent.method)
        assertTrue(f.balances("g1").first().isSettled, "Balance updates after settlement")
    }

    @Test
    fun partialPaymentsLeaveTheRest() = runTest {
        val f = fixture(SettleUpPrefill("m2", "m1", 30000, "INR"))
        f.vm.onIntent(SettleUpIntent.UseOutstanding(2))
        assertEquals("150", f.vm.state.value.amountText)
        f.vm.onIntent(SettleUpIntent.Save)
        f.vm.effects.first()
        assertEquals(listOf(Debt("m2", "m1", 15000, "INR")), f.balances("g1").first().debts)
    }

    @Test
    fun withNothingPrefilledItSuggestsYourOwnDebt() = runTest {
        val f = fixture(me = "u2")
        val state = f.vm.state.value
        assertEquals("m2", state.from, "Rahul owes, so he pays")
        assertEquals("m1", state.to)
        assertEquals("300", state.amountText)
    }

    @Test
    fun pickingTheSamePersonSwapsInsteadOfPayingYourself() = runTest {
        val f = fixture(SettleUpPrefill("m2", "m1", 30000, "INR"))
        f.vm.onIntent(SettleUpIntent.ToChanged("m2"))
        assertEquals("m1", f.vm.state.value.from)
        assertEquals("m2", f.vm.state.value.to)
        assertEquals(null, f.vm.state.value.outstanding, "Asha doesn't owe Rahul")
        f.vm.onIntent(SettleUpIntent.Swap)
        assertEquals("m2", f.vm.state.value.from)
    }

    @Test
    fun offlineExplainsItself() = runTest {
        val f = fixture(SettleUpPrefill("m2", "m1", 30000, "INR"))
        online = false
        f.vm.onIntent(SettleUpIntent.Save)
        val error = f.vm.state.first { !it.saving && it.formError != null }.formError
        assertEquals("You're offline or the server can't be reached. Try again in a moment.", error)
    }

    @Test
    fun screenShowsWhatIsOwedWithQuickAmounts() = runComposeUiTest {
        val state = SettleUpState(
            groupId = "g1",
            group = group,
            myMemberId = "m1",
            balances = com.roomsplits.shared.balance.GroupBalances(emptyMap(), listOf(Debt("m2", "m1", 30000, "INR"))),
            from = "m2",
            to = "m1",
            date = LocalDate(2026, 12, 5),
        )
        setContent { RoomSplitsTheme { SettleUpContent(state, {}, {}) } }
        onNodeWithText("Rahul owes you ₹300.00").assertExists()
        onNodeWithText("Full amount").assertExists()
        onNodeWithText("UPI").assertExists()
        onNodeWithContentDescription("Swap who paid and who was paid").assertExists()
    }

    @Test
    fun paymentsAppearInTheGroupAndCanBeDeleted() {
        val payment = Settlement(
            "s1", "g1", "m2", "m1", 30000, "INR", LocalDate(2026, 12, 3), "December", "UPI",
            createdBy = "u2", createdAt = t, updatedAt = t,
        )
        val intents = mutableListOf<GroupDetailIntent>()
        runComposeUiTest {
            setContent {
                RoomSplitsTheme {
                    GroupDetailContent(
                        GroupDetailState("g1", group = group, currentUserId = "u1", settlements = listOf(payment)),
                        { intents += it },
                        {},
                        {},
                        {},
                        SnackbarHostState(),
                    )
                }
            }
            onNodeWithContentDescription("Payment, Rahul paid you ₹300.00, UPI · December").performClick()
        }
        assertEquals(listOf<GroupDetailIntent>(GroupDetailIntent.AskDeleteSettlement(payment)), intents)
    }
}
