package com.roomsplits.app.ui.screens.groups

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
import com.roomsplits.app.data.sync.Outbox
import com.roomsplits.app.groupDetailViewModel
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.MemberRole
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
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class LeaveDeleteTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val now = Instant.fromEpochSeconds(0)
    private val group = Group(
        "g1", "Flat 4B", GroupType.HOME, "INR", true, "u1", now, now,
        listOf(
            Member("m1", "u1", "Asha", role = MemberRole.OWNER, joinedAt = now),
            Member("m2", "u2", "Rahul", joinedAt = now),
        ),
    )
    private val calls = mutableListOf<String>()

    private suspend fun viewModel(
        leaveStatus: HttpStatusCode = HttpStatusCode.NoContent,
    ): Pair<GroupDetailViewModel, GroupRepository> {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            if (request.method != HttpMethod.Get) calls += "${request.method.value} $path"
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when {
                path.endsWith("/leave") && leaveStatus != HttpStatusCode.NoContent ->
                    respond("""{"code":"conflict","message":"Delete the group instead."}""", leaveStatus, json)

                request.method == HttpMethod.Get -> respond(
                    AppJson.encodeToString(Group.serializer(), group),
                    HttpStatusCode.OK,
                    json,
                )

                else -> respond("", HttpStatusCode.NoContent)
            }
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", false))
        val db = DatabaseProvider(JvmSqlDriverFactory(null))
        val groups = GroupRepository(GroupApi(http), db)
        val vm =
            groupDetailViewModel(
                "g1",
                groups,
                ExpenseRepository(ExpenseApi(http), db, Outbox(db)),
                AuthRepository(AuthApi(http), SessionTokens(InMemoryTokenStorage()), db),
                db,
                http,
            )
        vm.state.first { it.group != null && !it.refreshing }
        return vm to groups
    }

    @Test
    fun leavingClosesTheScreenAndForgetsTheGroup() = runTest {
        val (vm, groups) = viewModel()
        vm.onIntent(GroupDetailIntent.AskGroupAction(GroupAction.Leave))
        vm.onIntent(GroupDetailIntent.ConfirmGroupAction)

        assertEquals(GroupDetailEffect.Closed, vm.effects.first())
        assertEquals(listOf("POST /groups/g1/leave"), calls)
        assertNull(groups.observeGroup("g1").first())
    }

    @Test
    fun deletingUsesTheDeleteEndpoint() = runTest {
        val (vm, _) = viewModel()
        vm.onIntent(GroupDetailIntent.AskGroupAction(GroupAction.Delete))
        vm.onIntent(GroupDetailIntent.ConfirmGroupAction)
        assertEquals(GroupDetailEffect.Closed, vm.effects.first())
        assertEquals(listOf("DELETE /groups/g1"), calls)
    }

    @Test
    fun refusalsAreExplainedAndTheScreenStays() = runTest {
        val (vm, groups) = viewModel(leaveStatus = HttpStatusCode.Conflict)
        vm.onIntent(GroupDetailIntent.AskGroupAction(GroupAction.Leave))
        vm.onIntent(GroupDetailIntent.ConfirmGroupAction)
        assertEquals(GroupDetailEffect.ShowMessage("Delete the group instead."), vm.effects.first())
        assertEquals("Flat 4B", groups.observeGroup("g1").first()?.name)
    }

    private fun menuFor(userId: String, expectDelete: Boolean) = runComposeUiTest {
        setContent {
            RoomSplitsTheme {
                GroupDetailContent(
                    state = GroupDetailState("g1", group = group, currentUserId = userId),
                    onIntent = {},
                    onBack = {},
                    onEdit = {},
                    onAddExpense = {},
                    snackbarHostState = SnackbarHostState(),
                )
            }
        }
        onNodeWithContentDescription("More options").performClick()
        onNodeWithText("Leave group").assertExists()
        if (expectDelete) {
            onNodeWithText(
                "Delete group",
            ).assertExists()
        } else {
            onNodeWithText("Delete group").assertDoesNotExist()
        }
    }

    @Test
    fun ownerCanLeaveOrDelete() = menuFor(userId = "u1", expectDelete = true)

    @Test
    fun membersCanOnlyLeave() = menuFor(userId = "u2", expectDelete = false)
}
