package com.roomsplits.app.ui.screens.expenses

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.LocalExpense
import com.roomsplits.app.data.repository.SyncState
import com.roomsplits.app.data.sync.Outbox
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseCategory
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.model.User
import com.roomsplits.shared.split.SplitInput
import com.roomsplits.shared.split.SplitMode
import com.roomsplits.shared.validation.ExpenseCheck
import com.roomsplits.shared.validation.ExpenseValidation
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
import kotlinx.serialization.builtins.ListSerializer
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class ExpenseEditorTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val now = Instant.fromEpochSeconds(0)
    private val group = Group(
        "g1", "Flat 4B", GroupType.HOME, "INR", true, "u1", now, now,
        listOf(
            Member("m1", "u1", "Asha", joinedAt = now),
            Member("m2", "u2", "Rahul", joinedAt = now),
            Member("m3", null, "Meera", joinedAt = now),
        ),
    )
    private var online = true
    private var posted: ExpenseRequest? = null
    private val stored = linkedMapOf<String, Expense>()

    class Repos(val groups: GroupRepository, val expenses: ExpenseRepository, val auth: AuthRepository)

    /** Repositories over a fake server that keeps expenses in [stored]. */
    private suspend fun repos(): Repos {
        val engine = MockEngine { request ->
            if (!online) throw IOException("offline")
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            val path = request.url.encodedPath
            fun reply(expense: Expense, status: HttpStatusCode = HttpStatusCode.OK) =
                respond(AppJson.encodeToString(Expense.serializer(), expense), status, json)
            when {
                path.endsWith("/restore") -> reply(stored.getValue(path.split("/")[4]))

                request.method == HttpMethod.Post || request.method == HttpMethod.Patch -> {
                    val body = AppJson.decodeFromString(ExpenseRequest.serializer(), (request.body as TextContent).text)
                    posted = body
                    val splits = (ExpenseValidation.check(body, setOf("m1", "m2", "m3")) as ExpenseCheck.Valid).splits
                    val expense = Expense(
                        body.id, "g1", body.description, body.amount, body.currency, body.date, body.splitMode,
                        body.payers, splits, body.notes, createdBy = "u1", createdAt = now, updatedAt = now,
                    )
                    stored[expense.id] = expense
                    reply(expense, if (request.method == HttpMethod.Post) HttpStatusCode.Created else HttpStatusCode.OK)
                }

                request.method == HttpMethod.Delete -> respond("", HttpStatusCode.NoContent)

                path.endsWith("/expenses") -> respond(
                    AppJson.encodeToString(ListSerializer(Expense.serializer()), stored.values.toList()),
                    HttpStatusCode.OK,
                    json,
                )

                else -> respond(AppJson.encodeToString(Group.serializer(), group), HttpStatusCode.OK, json)
            }
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", false))
        val db = DatabaseProvider(JvmSqlDriverFactory(null))
        val groups = GroupRepository(GroupApi(http), db)
        groups.refreshGroup("g1")
        val tokens = SessionTokens(InMemoryTokenStorage())
        val auth = AuthRepository(AuthApi(http), tokens, db)
        // Signed in the way a relaunch does it: stored tokens and user, then restore().
        tokens.set(AuthTokens("access", "refresh", Instant.fromEpochSeconds(Long.MAX_VALUE / 2000)))
        auth.updateUser(User("u1", "Asha", "asha@example.com", "INR", now))
        auth.restore()
        return Repos(groups, ExpenseRepository(ExpenseApi(http), db, Outbox(db)), auth)
    }

    private suspend fun Repos.editor(expenseId: String? = null): ExpenseEditorViewModel {
        val vm = ExpenseEditorViewModel("g1", expenseId, groups, expenses, auth, initialDate = LocalDate(2026, 12, 5))
        vm.state.first { it.group != null && (expenseId == null || it.editing != null) }
        return vm
    }

    private suspend fun setup(): Pair<ExpenseEditorViewModel, ExpenseRepository> {
        val repos = repos()
        return repos.editor() to repos.expenses
    }

    @Test
    fun defaultsToMePayingAndEveryoneSharing() = runTest {
        val (vm) = setup()
        val state = vm.state.value
        assertEquals("m1", state.paidBy)
        assertEquals(listOf("m1", "m2", "m3"), state.participantIds)
        assertEquals("m1", state.currentMemberId)
    }

    @Test
    fun previewSplitsEquallyAsYouType() = runTest {
        val (vm) = setup()
        vm.onIntent(ExpenseEditorIntent.AmountChanged("100"))
        assertEquals(mapOf("m1" to 3334L, "m2" to 3333L, "m3" to 3333L), vm.state.value.shares)
        vm.onIntent(ExpenseEditorIntent.ParticipantToggled("m3"))
        assertEquals(mapOf("m1" to 5000L, "m2" to 5000L), vm.state.value.shares)
    }

    @Test
    fun amountFieldIgnoresWhatCannotBeAnAmount() = runTest {
        val (vm) = setup()
        listOf("12", "12.", "12.5", "12.50").forEach {
            vm.onIntent(ExpenseEditorIntent.AmountChanged(it))
            assertEquals(it, vm.state.value.amountText)
        }
        listOf("12.505", "12a", "-3", "1.2.3").forEach {
            vm.onIntent(ExpenseEditorIntent.AmountChanged(it))
            assertEquals("12.50", vm.state.value.amountText, it)
        }
        assertTrue(ExpenseEditorViewModel.isAmountInput("1200", 0))
        assertFalse(ExpenseEditorViewModel.isAmountInput("12.5", 0))
    }

    @Test
    fun savingSendsTheExpenseAndClosesTheScreen() = runTest {
        val (vm, expenses) = setup()
        vm.onIntent(ExpenseEditorIntent.DescriptionChanged("Groceries"))
        vm.onIntent(ExpenseEditorIntent.AmountChanged("900"))
        vm.onIntent(ExpenseEditorIntent.PaidByChanged("m2"))
        vm.onIntent(ExpenseEditorIntent.ParticipantToggled("m1"))
        vm.onIntent(ExpenseEditorIntent.Save)

        assertEquals(ExpenseEditorEffect.Saved(offline = false), vm.effects.first())
        val sent = posted!!
        assertEquals(90000L, sent.amount)
        assertEquals(SplitMode.EQUAL, sent.splitMode)
        assertEquals(listOf(Payment("m2", 90000)), sent.payers)
        assertEquals(listOf("m2", "m3"), sent.splits.map { it.memberId })
        assertEquals(LocalDate(2026, 12, 5), sent.date)
        val saved = expenses.observeGroupExpenses("g1").first().single()
        assertEquals(listOf(45000L, 45000), saved.expense.splits.map { it.amount })
    }

    @Test
    fun savingOfflineStillSucceeds() = runTest {
        val (vm, expenses) = setup()
        online = false
        vm.onIntent(ExpenseEditorIntent.DescriptionChanged("Taxi"))
        vm.onIntent(ExpenseEditorIntent.AmountChanged("300"))
        vm.onIntent(ExpenseEditorIntent.Save)
        assertEquals(ExpenseEditorEffect.Saved(offline = true), vm.effects.first())
        assertEquals(SyncState.LOCAL_ONLY, expenses.observeGroupExpenses("g1").first().single().sync)
    }

    @Test
    fun problemsShowOnTheirFields() = runTest {
        val (vm) = setup()
        vm.onIntent(ExpenseEditorIntent.AllParticipantsToggled) // clears everyone
        vm.onIntent(ExpenseEditorIntent.Save)
        val errors = vm.state.first { !it.saving && it.errors.isNotEmpty() }.errors
        assertEquals("Add a description.", errors["description"])
        assertEquals("Enter an amount greater than zero.", errors["amount"])
        assertTrue(posted == null)

        vm.onIntent(ExpenseEditorIntent.DescriptionChanged("Rent"))
        vm.onIntent(ExpenseEditorIntent.AmountChanged("10"))
        vm.onIntent(ExpenseEditorIntent.Save)
        val next = vm.state.first { !it.saving && "splits" in it.errors }.errors
        assertEquals("Choose at least one person to split with.", next["splits"])
        assertTrue("description" !in next)
    }

    @Test
    fun exactAmountsShowWhatIsLeftAndOnlyValidSplitsSave() = runTest {
        val (vm) = setup()
        vm.onIntent(ExpenseEditorIntent.DescriptionChanged("Dinner"))
        vm.onIntent(ExpenseEditorIntent.AmountChanged("100"))
        vm.onIntent(ExpenseEditorIntent.SplitModeChanged(SplitMode.EXACT))
        vm.onIntent(ExpenseEditorIntent.SplitValueChanged("m1", "60"))
        assertEquals(
            SplitProgress("₹40.00 left of ₹100.00", SplitProgress.Status.Incomplete),
            vm.state.value.splitProgress,
        )

        vm.onIntent(ExpenseEditorIntent.Save)
        assertEquals("₹40.00 left to assign.", vm.state.first { !it.saving && "splits" in it.errors }.errors["splits"])
        assertTrue(posted == null, "An invalid split is never sent")

        vm.onIntent(ExpenseEditorIntent.SplitValueChanged("m2", "50"))
        assertEquals(SplitProgress.Status.Over, vm.state.value.splitProgress?.status)
        assertEquals("₹10.00 over the total", vm.state.value.splitProgress?.text)

        vm.onIntent(ExpenseEditorIntent.SplitValueChanged("m2", "40"))
        assertEquals(SplitProgress("All ₹100.00 assigned", SplitProgress.Status.Complete), vm.state.value.splitProgress)
        vm.onIntent(ExpenseEditorIntent.Save)
        assertEquals(ExpenseEditorEffect.Saved(offline = false), vm.effects.first())
        assertEquals(SplitMode.EXACT, posted!!.splitMode)
        // Meera has no value, so she isn't part of the split at all.
        assertEquals(listOf(SplitInput("m1", 6000), SplitInput("m2", 4000)), posted!!.splits)
    }

    @Test
    fun percentAndSharesPreviewTheMoney() = runTest {
        val (vm) = setup()
        vm.onIntent(ExpenseEditorIntent.AmountChanged("300"))
        vm.onIntent(ExpenseEditorIntent.SplitModeChanged(SplitMode.PERCENT))
        vm.onIntent(ExpenseEditorIntent.SplitValueChanged("m1", "50"))
        vm.onIntent(ExpenseEditorIntent.SplitValueChanged("m2", "33.33"))
        assertEquals("16.67% left", vm.state.value.splitProgress?.text)
        assertTrue(vm.state.value.shares.isEmpty(), "No preview until it adds up")
        vm.onIntent(ExpenseEditorIntent.SplitValueChanged("m3", "16.67"))
        assertEquals(mapOf("m1" to 15000L, "m2" to 9999L, "m3" to 5001L), vm.state.value.shares)
        vm.onIntent(ExpenseEditorIntent.SplitValueChanged("m3", "16.675"))
        assertEquals("16.67", vm.state.value.splitText("m3"), "Percentages take two decimals at most")

        // Shares start at one each, so switching gives an equal split straight away.
        vm.onIntent(ExpenseEditorIntent.SplitModeChanged(SplitMode.SHARES))
        assertEquals("3 shares in total", vm.state.value.splitProgress?.text)
        vm.onIntent(ExpenseEditorIntent.SplitValueChanged("m1", "2"))
        assertEquals(mapOf("m1" to 15000L, "m2" to 7500L, "m3" to 7500L), vm.state.value.shares)
        vm.onIntent(ExpenseEditorIntent.SplitValueChanged("m1", "1.5"))
        assertEquals("2", vm.state.value.splitText("m1"), "Shares are whole numbers")

        // Going back to percent keeps what was typed there.
        vm.onIntent(ExpenseEditorIntent.SplitModeChanged(SplitMode.PERCENT))
        assertEquals("50", vm.state.value.splitText("m1"))
    }

    @Test
    fun modeSwitcherAndPerPersonFields() = runComposeUiTest {
        val state = ExpenseEditorState(
            groupId = "g1",
            group = group,
            currentMemberId = "m1",
            amountText = "100",
            date = LocalDate(2026, 12, 5),
            paidBy = "m1",
            splitMode = SplitMode.PERCENT,
            splitTexts = mapOf(SplitMode.PERCENT to mapOf("m1" to "70", "m2" to "20")),
        )
        setContent { RoomSplitsTheme { ExpenseEditorContent(state, {}, {}) } }
        listOf("Equally", "Exact", "Percent", "Shares").forEach { onNodeWithText(it).assertExists() }
        onNodeWithContentDescription("Percent for Rahul").assertExists()
        onNodeWithText("10% left").assertExists()
    }

    @Test
    fun severalPeopleCanPay() = runTest {
        val (vm, expenses) = setup()
        vm.onIntent(ExpenseEditorIntent.DescriptionChanged("Dinner"))
        vm.onIntent(ExpenseEditorIntent.AmountChanged("900"))
        vm.onIntent(ExpenseEditorIntent.MultiplePayersChanged(true))
        // Starts with the single payer covering it all, so it adds up straight away.
        assertEquals(listOf(Payment("m1", 90000)), vm.state.value.payers)
        assertEquals("Payments add up to ₹900.00", vm.state.value.payerProgress?.text)

        vm.onIntent(ExpenseEditorIntent.PaidAmountChanged("m1", "600"))
        assertEquals(
            SplitProgress("₹300.00 still to cover", SplitProgress.Status.Incomplete),
            vm.state.value.payerProgress,
        )
        vm.onIntent(ExpenseEditorIntent.Save)
        assertEquals(
            "₹300.00 of the total still needs a payer.",
            vm.state.first { !it.saving && "payers" in it.errors }.errors["payers"],
        )
        assertTrue(posted == null)

        vm.onIntent(ExpenseEditorIntent.PaidAmountChanged("m2", "300"))
        vm.onIntent(ExpenseEditorIntent.Save)
        assertEquals(ExpenseEditorEffect.Saved(offline = false), vm.effects.first())
        assertEquals(listOf(Payment("m1", 60000), Payment("m2", 30000)), posted!!.payers)
        val saved = expenses.observeGroupExpenses("g1").first().single().expense
        assertEquals(listOf(-30000L, 0L, 30000L), listOf("m1", "m2", "m3").map(saved::netFor))
    }

    @Test
    fun pickingOnePayerAgainLeavesMultipleMode() = runTest {
        val (vm) = setup()
        vm.onIntent(ExpenseEditorIntent.AmountChanged("50"))
        vm.onIntent(ExpenseEditorIntent.MultiplePayersChanged(true))
        vm.onIntent(ExpenseEditorIntent.PaidByChanged("m3"))
        assertFalse(vm.state.value.multiplePayers)
        assertEquals(listOf(Payment("m3", 5000)), vm.state.value.payers)
    }

    @Test
    fun payersCardShowsWhatIsLeftToCover() = runComposeUiTest {
        val state = ExpenseEditorState(
            groupId = "g1",
            group = group,
            currentMemberId = "m1",
            amountText = "100",
            date = LocalDate(2026, 12, 5),
            paidBy = "m1",
            participants = setOf("m1", "m2", "m3"),
            multiplePayers = true,
            paidTexts = mapOf("m1" to "70"),
        )
        setContent { RoomSplitsTheme { ExpenseEditorContent(state, {}, {}) } }
        onNodeWithText("Multiple people").assertExists()
        onNodeWithText("Who paid").assertExists()
        onNodeWithContentDescription("Amount Rahul paid").assertExists()
        onNodeWithText("₹30.00 still to cover").assertExists()
    }

    @Test
    fun categoryFollowsTheDescriptionUntilPicked() = runTest {
        val (vm) = setup()
        vm.onIntent(ExpenseEditorIntent.DescriptionChanged("Uber"))
        assertEquals(ExpenseCategory.TRANSPORT, vm.state.value.category)
        vm.onIntent(ExpenseEditorIntent.DescriptionChanged("Uber to the movies"))
        assertEquals(ExpenseCategory.TRANSPORT, vm.state.value.category, "First match wins")
        vm.onIntent(ExpenseEditorIntent.DescriptionChanged("Snacks"))
        assertEquals(ExpenseCategory.DINING, vm.state.value.category)
        vm.onIntent(ExpenseEditorIntent.DescriptionChanged("Something"))
        assertEquals(ExpenseCategory.GENERAL, vm.state.value.category)

        vm.onIntent(ExpenseEditorIntent.CategoryChanged(ExpenseCategory.HOUSEHOLD))
        vm.onIntent(ExpenseEditorIntent.DescriptionChanged("Dinner"))
        assertEquals(ExpenseCategory.HOUSEHOLD, vm.state.value.category, "A picked category sticks")

        vm.onIntent(ExpenseEditorIntent.AmountChanged("10"))
        vm.onIntent(ExpenseEditorIntent.Save)
        vm.effects.first()
        assertEquals(ExpenseCategory.HOUSEHOLD, posted!!.category)
    }

    @Test
    fun anExpenseCanBeInAnotherCurrency() = runTest {
        val (vm) = setup()
        vm.onIntent(ExpenseEditorIntent.DescriptionChanged("Hotel"))
        vm.onIntent(ExpenseEditorIntent.AmountChanged("12.50"))
        vm.onIntent(ExpenseEditorIntent.CurrencyChanged("JPY"))
        assertEquals("", vm.state.value.amountText, "Yen has no decimals, so 12.50 can't stay")
        vm.onIntent(ExpenseEditorIntent.AmountChanged("4000"))
        vm.onIntent(ExpenseEditorIntent.CurrencyChanged("THB"))
        assertEquals("4000", vm.state.value.amountText, "Whole numbers fit any currency")
        vm.onIntent(ExpenseEditorIntent.Save)
        assertEquals(ExpenseEditorEffect.Saved(offline = false), vm.effects.first())
        assertEquals("THB", posted!!.currency)
        assertEquals(4000_00L, posted!!.amount)
    }

    @Test
    fun screenShowsPerPersonAmounts() = runComposeUiTest {
        val state = ExpenseEditorState(
            groupId = "g1",
            group = group,
            currentMemberId = "m1",
            description = "Dinner",
            amountText = "90",
            date = LocalDate(2026, 12, 5),
            paidBy = "m1",
            participants = setOf("m1", "m2"),
        )
        setContent { RoomSplitsTheme { ExpenseEditorContent(state, {}, {}) } }
        onNodeWithText("Everyone ticked pays the same.").assertExists()
        assertEquals(2, onAllNodesWithText("₹45.00").fetchSemanticsNodes().size)
        onNodeWithContentDescription("Cancel").assertExists()
        onNodeWithText("Rahul").assertExists()
        onNodeWithText("Meera").assertExists()
    }

    @Test
    fun expenseRowsSayWhatItMeansForYou() {
        val expense = Expense(
            "e1", "g1", "Dinner", 90000, "INR", LocalDate(2026, 12, 5), SplitMode.EQUAL,
            listOf(Payment("m1", 90000)),
            listOf(
                ExpenseSplit("m1", 0, 30000),
                ExpenseSplit("m2", 0, 30000),
                ExpenseSplit("m3", 0, 30000),
            ),
            createdBy = "u1", createdAt = now, updatedAt = now,
        )
        assertEquals(Impact(ImpactKind.Lent, 60000), impact(expense, "m1"))
        assertEquals(Impact(ImpactKind.Borrowed, 30000), impact(expense, "m2"))
        assertEquals(Impact(ImpactKind.NotInvolved, null), impact(expense, "m4"))
        assertEquals("You paid ₹900.00", paidSummary(expense, group, "m1"))
        assertEquals("Asha paid ₹900.00", paidSummary(expense, group, "m2"))
        val shared = expense.copy(payers = listOf(Payment("m1", 50000), Payment("m2", 40000)))
        assertEquals("2 people paid ₹900.00", paidSummary(shared, group, "m3"))

        runComposeUiTest {
            setContent {
                RoomSplitsTheme {
                    ExpenseList(listOf(LocalExpense(expense, SyncState.LOCAL_ONLY)), group, myMemberId = "m2")
                }
            }
            onNodeWithText("December 2026").assertExists()
            onNodeWithContentDescription(
                "Dinner, General, ₹900.00, Asha paid ₹900.00, you borrowed ₹300.00, Not synced yet",
            ).assertExists()
        }
    }
}
