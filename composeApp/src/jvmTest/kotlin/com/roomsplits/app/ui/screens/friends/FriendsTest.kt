package com.roomsplits.app.ui.screens.friends

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.ExperimentalTestApi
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
import com.roomsplits.app.domain.Friend
import com.roomsplits.app.domain.GetFriends
import com.roomsplits.app.domain.GetOverallBalances
import com.roomsplits.app.domain.buildFriends
import com.roomsplits.app.groupsViewModel
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.balance.Debt
import com.roomsplits.shared.balance.FriendBalance
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.model.User
import com.roomsplits.shared.split.SplitMode
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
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
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class FriendsTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val t = Instant.fromEpochSeconds(0)
    private fun member(id: String, user: String?, name: String, email: String? = null) =
        Member(id, user, name, email, joinedAt = t)

    /** Asha (u1) shares a flat with Rahul and a placeholder Pat, and has a 1:1 with Meera (no account). */
    private val flat = Group(
        "flat", "Flat 4B", GroupType.HOME, "INR", true, "u1", t, t,
        listOf(member("f1", "u1", "Asha"), member("f2", "u2", "Rahul", "rahul@example.com"), member("f3", null, "Pat")),
    )
    private val withMeera = Group(
        "d1", "Asha & Meera", GroupType.DIRECT, "INR", true, "u1", t, t,
        listOf(member("d1a", "u1", "Asha"), member("d1b", null, "Meera")),
    )
    private val withRahul = Group(
        "d2", "Asha & Rahul", GroupType.DIRECT, "INR", true, "u1", t, t,
        listOf(member("d2a", "u1", "Asha"), member("d2b", "u2", "Rahul", "rahul@example.com")),
    )

    @Test
    fun friendsComeFromEveryGroupAndMergeByAccount() {
        val balances = listOf(
            FriendBalance(
                "u2",
                "Rahul",
                mapOf("INR" to 30000L),
                mapOf(
                    "flat" to mapOf("INR" to 50000L),
                    "d2" to mapOf("INR" to -20000L),
                ),
            ),
        )
        val friends = buildFriends("u1", listOf(flat, withMeera, withRahul), balances)
        assertEquals(
            listOf("Rahul", "Meera"),
            friends.map {
                it.name
            },
            "Balances first; placeholder Pat has none and isn't a 1:1 friend",
        )

        val rahul = friends.first()
        assertEquals(listOf("flat", "d2"), rahul.groupIds)
        assertEquals("d2", rahul.directGroupId)
        assertEquals(mapOf("INR" to 30000L), rahul.amounts)
        assertEquals("f2", rahul.memberIn(flat))
        assertEquals("d2b", rahul.memberIn(withRahul))

        val meera = friends.last()
        assertEquals("member:d1b", meera.key)
        assertEquals(false, meera.hasAccount)
        assertEquals("d1", meera.directGroupId)

        // A placeholder in a normal group appears once money is involved.
        val withPat =
            buildFriends(
                "u1",
                listOf(flat),
                listOf(FriendBalance("member:f3", "Pat", mapOf("INR" to -500L), emptyMap())),
            )
        assertEquals(listOf("Pat", "Rahul"), withPat.map { it.name })
    }

    private val calls = mutableListOf<String>()

    private suspend fun repos(
        groups: List<Group>,
        expenses: List<Expense> = emptyList(),
    ): Triple<GroupRepository, GetFriends, AuthRepository> {
        val engine = MockEngine { request ->
            calls += "${request.method.value} ${request.url.encodedPath}"
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            if (request.method == HttpMethod.Post && request.url.encodedPath == "/friends") {
                respond(AppJson.encodeToString(Group.serializer(), withRahul), HttpStatusCode.Created, json)
            } else {
                respond("""{"code":"internal","message":"x"}""", HttpStatusCode.InternalServerError, json)
            }
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", false))
        val db = DatabaseProvider(JvmSqlDriverFactory(null))
        groups.forEach { db.get().groupQueries.upsert(it.id, 0, 0, AppJson.encodeToString(Group.serializer(), it)) }
        expenses.forEach {
            db.get().expenseQueries.upsert(
                it.id,
                it.groupId,
                it.date.toString(),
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
        val groupRepo = GroupRepository(GroupApi(http), db)
        val expensesRepo = ExpenseRepository(ExpenseApi(http), db, Outbox(db))
        val settlements = SettlementRepository(SettlementApi(http), db)
        return Triple(
            groupRepo,
            GetFriends(groupRepo, GetOverallBalances(groupRepo, expensesRepo, settlements, auth), auth),
            auth,
        )
    }

    @Test
    fun oneToOneExpensesCountTowardsTheFriendsBalance() = runTest {
        // A movie in the 1:1 group with Rahul: Asha paid ₹500, half is his.
        val movie = Expense(
            "e1", "d2", "Movie", 50000, "INR", LocalDate(2026, 12, 1), SplitMode.EQUAL,
            listOf(Payment("d2a", 50000)), listOf(ExpenseSplit("d2a", 0, 25000), ExpenseSplit("d2b", 0, 25000)),
            createdBy = "u1", createdAt = t, updatedAt = t,
        )
        val (groups, getFriends, auth) = repos(listOf(flat, withRahul), listOf(movie))
        val vm = FriendDetailViewModel("u2", groups, getFriends, auth)
        val state = vm.state.first { it.friend != null && it.shared.isNotEmpty() }
        assertEquals(mapOf("INR" to 25000L), state.friend!!.amounts)
        val direct = state.shared.single { it.group.isDirect }
        assertEquals(listOf(Debt("d2b", "d2a", 25000, "INR")), direct.settle)
    }

    @Test
    fun addingAnExpenseCreatesTheOneToOneGroupTheFirstTime() = runTest {
        val (groups, getFriends, auth) = repos(listOf(flat))
        val vm = FriendDetailViewModel("u2", groups, getFriends, auth)
        vm.state.first { it.friend != null }
        vm.onIntent(FriendDetailIntent.AddExpense)
        assertEquals(FriendDetailEffect.OpenExpenseEditor("d2"), vm.effects.first())
        assertEquals(listOf("POST /friends"), calls)

        // Once it exists, no second request.
        vm.state.first { it.friend?.directGroupId == "d2" }
        vm.onIntent(FriendDetailIntent.AddExpense)
        assertEquals(FriendDetailEffect.OpenExpenseEditor("d2"), vm.effects.first())
        assertEquals(1, calls.count { it == "POST /friends" })
    }

    @Test
    fun theGroupsListLeavesOneToOneGroupsToFriends() = runTest {
        val db = DatabaseProvider(JvmSqlDriverFactory(null))
        listOf(flat, withMeera).forEach {
            db.get().groupQueries.upsert(it.id, 0, 0, AppJson.encodeToString(Group.serializer(), it))
        }
        val http =
            createHttpClient(
                MockEngine {
                    respond("", HttpStatusCode.ServiceUnavailable)
                },
                AppConfig("https://api.test", false),
            )
        val auth = AuthRepository(AuthApi(http), SessionTokens(InMemoryTokenStorage()), db)
        val vm =
            groupsViewModel(
                GroupRepository(GroupApi(http), db),
                ExpenseRepository(ExpenseApi(http), db, Outbox(db)),
                auth,
                db,
                http,
            )
        assertEquals(listOf("flat"), vm.state.first { !it.loading }.groups.map { it.id })
    }

    @Test
    fun friendScreensShowBalancesAndSettle() {
        val rahul = Friend(
            "u2",
            "Rahul",
            "rahul@example.com",
            mapOf("INR" to 30000L),
            mapOf("flat" to mapOf("INR" to 30000L)),
            directGroupId = null,
            groupIds = listOf("flat"),
        )
        var settled: Pair<String, Debt>? = null
        runComposeUiTest {
            setContent {
                RoomSplitsTheme {
                    FriendDetailContent(
                        FriendDetailState(
                            "u2",
                            rahul,
                            listOf(SharedGroup(flat, mapOf("INR" to 30000L), listOf(Debt("f2", "f1", 30000, "INR")))),
                            "u1",
                        ),
                        {},
                        {},
                        {},
                        { groupId, debt -> settled = groupId to debt },
                        SnackbarHostState(),
                    )
                }
            }
            onNodeWithText("Rahul owes you ₹300.00").assertExists()
            onNodeWithText("Add expense with Rahul").assertExists()
            onNodeWithText("Flat 4B").assertExists()
            onNodeWithText("Settle").performClick()
        }
        assertEquals("flat" to Debt("f2", "f1", 30000, "INR"), settled)

        runComposeUiTest {
            setContent {
                RoomSplitsTheme {
                    FriendsContent(FriendsState(listOf(rahul), loading = false), {}, {}, SnackbarHostState())
                }
            }
            onNodeWithText("owes you").assertExists()
            onNodeWithText("₹300.00").assertExists()
            onNodeWithText("Add friend", useUnmergedTree = true).assertExists()
        }
    }
}
