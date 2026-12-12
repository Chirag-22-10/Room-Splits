package com.roomsplits.app.ui.screens.groups

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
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
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.sync.Outbox
import com.roomsplits.app.groupsViewModel
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.balance.BalanceCalculator
import com.roomsplits.shared.balance.Debt
import com.roomsplits.shared.balance.GroupBalances
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.model.User
import com.roomsplits.shared.split.SplitMode
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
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
class BalancesScreenTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val t = Instant.fromEpochSeconds(0)
    private val group = Group(
        "g1", "Flat 4B", GroupType.HOME, "INR", true, "u1", t, t,
        listOf(
            Member("m1", "u1", "Asha", joinedAt = t),
            Member("m2", "u2", "Rahul", joinedAt = t),
            Member("m3", null, "Meera", joinedAt = t),
        ),
    )

    /** Asha paid ₹900 for all three: Rahul and Meera owe her ₹300 each. */
    private val dinner = Expense(
        "e1", "g1", "Dinner", 90000, "INR", LocalDate(2026, 12, 1), SplitMode.EQUAL,
        listOf(Payment("m1", 90000)),
        listOf(ExpenseSplit("m1", 0, 30000), ExpenseSplit("m2", 0, 30000), ExpenseSplit("m3", 0, 30000)),
        createdBy = "u1", createdAt = t, updatedAt = t,
    )
    private val balances = BalanceCalculator.forGroup(listOf(dinner), emptyList())

    private fun showTab(balances: GroupBalances) = runComposeUiTest {
        setContent {
            RoomSplitsTheme {
                GroupDetailContent(
                    state = GroupDetailState(
                        "g1",
                        group = group,
                        currentUserId = "u1",
                        tab = GroupTab.Balances,
                        balances = balances,
                    ),
                    onIntent = {},
                    onBack = {},
                    onEdit = {},
                    onAddExpense = {},
                    snackbarHostState = SnackbarHostState(),
                )
            }
        }
        onNodeWithText("You are owed").assertExists()
        // In your summary and in your own row of everyone's balances.
        assertEquals(2, onAllNodesWithText("₹600.00").fetchSemanticsNodes().size)
        onNodeWithContentDescription("Rahul pays you ₹300.00").assertExists()
        onNodeWithText("Everyone's balance").assertExists()
        onNodeWithText(
            "Simplified to as few payments as possible. You can turn this off in group settings.",
        ).assertExists()
    }

    @Test
    fun balancesTabShowsWhoPaysWhom() = showTab(balances)

    @Test
    fun settleOpensTheSettleUpFlowForThatDebt() {
        var settled: Debt? = null
        runComposeUiTest {
            setContent {
                RoomSplitsTheme { BalancesTab(group, balances, myMemberId = "m2", onSettle = { settled = it }) }
            }
            // From Rahul's side: his own payment is listed first.
            onNodeWithText("You pay Asha").assertExists()
            onNodeWithText("Meera pays Asha").assertExists()
            onAllNodesWithText("Settle")[0].performClick()
        }
        assertEquals(Debt("m2", "m1", 30000, "INR"), settled)
    }

    @Test
    fun settledGroupsSaySo() = runComposeUiTest {
        setContent { RoomSplitsTheme { BalancesTab(group, GroupBalances.Empty, myMemberId = "m1", onSettle = {}) } }
        onNodeWithText("All settled up").assertExists()
    }

    @Test
    fun homeSummarisesWhatYouAreOwedAndEachGroup() = runTest {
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
        val http =
            createHttpClient(
                MockEngine {
                    respondError(HttpStatusCode.ServiceUnavailable)
                },
                AppConfig("https://api.test", false),
            )
        val tokens = SessionTokens(InMemoryTokenStorage())
        tokens.set(AuthTokens("a", "r", Instant.fromEpochSeconds(Long.MAX_VALUE / 2000)))
        val auth = AuthRepository(AuthApi(http), tokens, db)
        auth.updateUser(User("u2", "Rahul", "rahul@example.com", "INR", t))
        auth.restore()

        val vm =
            groupsViewModel(
                GroupRepository(GroupApi(http), db),
                ExpenseRepository(ExpenseApi(http), db, Outbox(db)),
                auth,
                db,
                http,
            )
        val state = vm.state.first { it.groupBalances.isNotEmpty() }
        assertEquals(mapOf("INR" to -30000L), state.youOwe)
        assertEquals(emptyMap(), state.owedToYou)
        assertEquals(mapOf("g1" to mapOf("INR" to -30000L)), state.groupBalances)
    }

    @Test
    fun homeCardsShowEachGroupsBalance() = runComposeUiTest {
        val state = GroupsState(
            groups = listOf(group),
            owedToYou = mapOf("INR" to 60000),
            youOwe = mapOf("USD" to -1250),
            groupBalances = mapOf("g1" to mapOf("INR" to 60000)),
            loading = false,
        )
        setContent { RoomSplitsTheme { GroupsContent(state, {}, {}, {}, SnackbarHostState()) } }
        onNodeWithText("You are owed").assertExists()
        onNodeWithText("You owe").assertExists()
        onNodeWithText("$12.50").assertExists()
        onNodeWithText("you are owed ₹600.00").assertExists()
    }
}
