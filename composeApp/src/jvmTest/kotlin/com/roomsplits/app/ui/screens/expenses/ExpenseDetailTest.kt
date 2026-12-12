package com.roomsplits.app.ui.screens.expenses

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
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.LocalExpense
import com.roomsplits.app.data.repository.SyncState
import com.roomsplits.app.data.sync.Outbox
import com.roomsplits.app.groupDetailViewModel
import com.roomsplits.app.ui.screens.groups.GroupDetailIntent
import com.roomsplits.app.ui.screens.groups.GroupDetailViewModel
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.api.ExpenseRequest
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.model.ReceiptInfo
import com.roomsplits.shared.model.User
import com.roomsplits.shared.result.AppResult
import com.roomsplits.shared.split.SplitInput
import com.roomsplits.shared.split.SplitMode
import io.ktor.client.HttpClient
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
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class ExpenseDetailTest {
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

    /** ₹900 rent split by percentage, paid by Asha and Rahul together. */
    private val rent = Expense(
        "e1", "g1", "Rent", 90000, "INR", LocalDate(2026, 12, 1), SplitMode.PERCENT,
        listOf(Payment("m1", 60000), Payment("m2", 30000)),
        listOf(ExpenseSplit("m1", 5000, 45000), ExpenseSplit("m2", 2500, 22500), ExpenseSplit("m3", 2500, 22500)),
        notes = "December", createdBy = "u2", createdAt = now, updatedAt = now,
    )
    private val calls = mutableListOf<String>()

    /** A real 1x1 PNG, so the thumbnail can actually be decoded and drawn. */
    private val png = java.util.Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==",
    )
    private var uploaded: ByteArray? = null
    private var patched: ExpenseRequest? = null
    private var deleted = false

    private class Fixture(
        val groups: GroupRepository,
        val expenses: ExpenseRepository,
        val auth: AuthRepository,
        val http: HttpClient,
        val db: DatabaseProvider,
    )

    private suspend fun fixture(): Fixture {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            if (request.method != HttpMethod.Get) calls += "${request.method.value} $path"
            fun reply(expense: Expense) =
                respond(AppJson.encodeToString(Expense.serializer(), expense), HttpStatusCode.OK, json)
            when {
                path.endsWith("/receipt") && request.method == HttpMethod.Put -> {
                    uploaded = (request.body as io.ktor.http.content.ByteArrayContent).bytes()
                    reply(rent.copy(receipt = ReceiptInfo("image/png", Instant.fromEpochSeconds(5))))
                }

                path.endsWith("/receipt") && request.method == HttpMethod.Get ->
                    respond(png, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "image/png"))

                path.endsWith("/receipt") && request.method == HttpMethod.Delete -> reply(rent)

                request.method == HttpMethod.Delete -> {
                    deleted = true
                    respond("", HttpStatusCode.NoContent)
                }

                path.endsWith("/restore") -> {
                    deleted = false
                    reply(rent)
                }

                request.method == HttpMethod.Patch -> {
                    val body = AppJson.decodeFromString(ExpenseRequest.serializer(), (request.body as TextContent).text)
                    patched = body
                    reply(rent.copy(description = body.description))
                }

                path.endsWith("/expenses") -> respond(
                    AppJson.encodeToString(
                        ListSerializer(Expense.serializer()),
                        if (deleted) emptyList() else listOf(rent),
                    ),
                    HttpStatusCode.OK,
                    json,
                )

                else -> respond(AppJson.encodeToString(Group.serializer(), group), HttpStatusCode.OK, json)
            }
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", false))
        val db = DatabaseProvider(JvmSqlDriverFactory(null))
        val groups = GroupRepository(GroupApi(http), db)
        val expenses = ExpenseRepository(ExpenseApi(http), db, Outbox(db))
        groups.refreshGroup("g1")
        expenses.refresh("g1")
        val tokens = SessionTokens(InMemoryTokenStorage())
        tokens.set(AuthTokens("access", "refresh", Instant.fromEpochSeconds(Long.MAX_VALUE / 2000)))
        val auth = AuthRepository(AuthApi(http), tokens, db)
        auth.updateUser(User("u1", "Asha", "asha@example.com", "INR", now))
        auth.restore()
        return Fixture(groups, expenses, auth, http, db)
    }

    @Test
    fun editingPrefillsEverythingAndSavesChanges() = runTest {
        val f = fixture()
        val vm = ExpenseEditorViewModel("g1", "e1", f.groups, f.expenses, f.auth)
        val state = vm.state.first { it.editing != null }
        assertTrue(state.isEditing)
        assertEquals("Rent", state.description)
        assertEquals("900", state.amountText)
        assertEquals(LocalDate(2026, 12, 1), state.date)
        assertEquals(SplitMode.PERCENT, state.splitMode)
        assertEquals("50", state.splitText("m1"))
        assertEquals("25", state.splitText("m3"))
        assertTrue(state.multiplePayers)
        assertEquals(mapOf("m1" to "600", "m2" to "300"), state.paidTexts)

        vm.onIntent(ExpenseEditorIntent.DescriptionChanged("Rent (December)"))
        vm.onIntent(ExpenseEditorIntent.Save)
        assertEquals(ExpenseEditorEffect.Saved(offline = false), vm.effects.first())
        assertEquals(listOf("PATCH /groups/g1/expenses/e1"), calls)
        val sent = patched!!
        assertEquals("e1", sent.id)
        assertEquals(listOf(SplitInput("m1", 5000), SplitInput("m2", 2500), SplitInput("m3", 2500)), sent.splits)
        assertEquals("Rent (December)", f.expenses.get("e1")?.expense?.description)
    }

    @Test
    fun deletingClosesWithTheExpenseForUndo() = runTest {
        val f = fixture()
        val vm = ExpenseDetailViewModel("g1", "e1", f.groups, f.expenses, f.auth)
        val state = vm.state.first { it.expense != null && it.group != null }
        assertEquals("Rahul", state.addedBy)
        vm.onIntent(ExpenseDetailIntent.Delete)
        assertEquals(ExpenseDetailEffect.Deleted(rent), vm.effects.first())
        assertNull(f.expenses.get("e1"))

        // The group screen's undo brings it back.
        val groupVm = groupDetailViewModel("g1", f.groups, f.expenses, f.auth, f.db, f.http)
        groupVm.onIntent(GroupDetailIntent.RestoreExpense(rent))
        // The undo shows it straight away as "saving"; wait for the server to confirm it.
        val restored = groupVm.state.first { state -> state.expenses.any { it.sync == SyncState.SYNCED } }
        assertEquals(listOf("e1"), restored.expenses.map { it.expense.id })
        assertEquals(listOf("DELETE /groups/g1/expenses/e1", "POST /groups/g1/expenses/e1/restore"), calls)
    }

    @Test
    fun aDeletedElsewhereExpenseClosesTheScreen() = runTest {
        val f = fixture()
        val vm = ExpenseDetailViewModel("g1", "missing", f.groups, f.expenses, f.auth)
        assertEquals(ExpenseDetailEffect.Gone, vm.effects.first())
    }

    @Test
    fun attachingAReceiptUploadsAndShowsIt() = runTest {
        val f = fixture()
        val vm = ExpenseDetailViewModel("g1", "e1", f.groups, f.expenses, f.auth)
        vm.state.first { it.expense != null }
        vm.onIntent(ExpenseDetailIntent.AttachReceipt(null)) // picker cancelled: nothing happens
        assertTrue(calls.isEmpty())

        vm.onIntent(ExpenseDetailIntent.AttachReceipt(png))
        val state = vm.state.first { it.receiptBytes != null }
        assertTrue(png.contentEquals(uploaded))
        assertTrue(png.contentEquals(state.receiptBytes))
        assertEquals("image/png", f.expenses.get("e1")?.expense?.receipt?.contentType)
        assertEquals(listOf("PUT /groups/g1/expenses/e1/receipt"), calls, "Shown from memory, not downloaded again")

        vm.onIntent(ExpenseDetailIntent.RemoveReceipt)
        vm.state.first { it.expense?.expense?.receipt == null && it.receiptBytes == null }
        assertEquals("DELETE /groups/g1/expenses/e1/receipt", calls.last())
    }

    @Test
    fun otherDevicesDownloadTheReceipt() = runTest {
        val f = fixture()
        // Another device attached a receipt; this one only knows from the expense list.
        f.expenses.attachReceipt(f.expenses.get("e1")!!, png)
        val fresh = ExpenseRepository(ExpenseApi(f.http), f.db, Outbox(f.db))
        val vm = ExpenseDetailViewModel("g1", "e1", f.groups, fresh, f.auth)
        assertTrue(png.contentEquals(vm.state.first { it.receiptBytes != null }.receiptBytes))
    }

    @Test
    fun receiptsNeedASyncedExpenseAndARealImage() = runTest {
        val f = fixture()
        val local = f.expenses.get("e1")!!
        val pending = f.expenses.attachReceipt(local.copy(sync = SyncState.LOCAL_ONLY), png)
        assertEquals(
            "Wait until this expense has synced, then add the receipt.",
            (pending as AppResult.Failure).error.message,
        )
        val notImage = f.expenses.attachReceipt(local, "hello".encodeToByteArray())
        assertEquals("Choose a JPEG, PNG or WebP photo.", (notImage as AppResult.Failure).error.message)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun receiptThumbnailOpensFullScreen() = runComposeUiTest {
        val withReceipt = rent.copy(receipt = ReceiptInfo("image/png", now))
        val state = ExpenseDetailState(LocalExpense(withReceipt, SyncState.SYNCED), group, "u1", receiptBytes = png)
        setContent { RoomSplitsTheme { ExpenseDetailContent(state, {}, {}, {}, SnackbarHostState()) } }
        onNodeWithContentDescription("Receipt photo. Opens full screen.").performClick()
        onNodeWithContentDescription("Receipt photo").assertExists()
        onNodeWithText("Replace").assertExists()
    }

    @Test
    fun detailShowsTheFullBreakdown() = runComposeUiTest {
        val state = ExpenseDetailState(LocalExpense(rent, SyncState.SYNCED), group, currentUserId = "u1")
        setContent { RoomSplitsTheme { ExpenseDetailContent(state, {}, {}, {}, SnackbarHostState()) } }
        onNodeWithText("₹900.00").assertExists()
        onNodeWithText("1 December 2026 · added by Rahul").assertExists()
        onNodeWithText("You lent ₹150.00").assertExists()
        onNodeWithText("Paid by 2 people").assertExists()
        onNodeWithText("Split by percentage").assertExists()
        onNodeWithText("50%").assertExists()
        onNodeWithText("December").assertExists()
        onNodeWithContentDescription("Edit expense").assertExists()
        onNodeWithContentDescription("Delete expense").assertExists()
    }
}
