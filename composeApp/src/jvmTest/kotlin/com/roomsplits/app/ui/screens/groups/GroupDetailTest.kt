package com.roomsplits.app.ui.screens.groups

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
import com.roomsplits.shared.result.AppError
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
import kotlinx.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class GroupDetailTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val now = Instant.fromEpochSeconds(0)
    private val group = Group(
        id = "g1",
        name = "Flat 4B",
        type = GroupType.HOME,
        currency = "INR",
        createdBy = "u1",
        createdAt = now,
        updatedAt = now,
        members = listOf(
            Member("m1", "u1", "Asha Mehta", "asha@example.com", MemberRole.OWNER, now),
            Member("m2", "u2", "Rahul Verma", "rahul@example.com", MemberRole.MEMBER, now),
            Member("m3", null, "Priya", null, MemberRole.MEMBER, now),
        ),
    )

    private fun viewModel(respond: (String) -> Pair<HttpStatusCode, String>?): GroupDetailViewModel {
        val engine = MockEngine { request ->
            val (status, body) = respond(request.url.encodedPath) ?: throw IOException("offline")
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", false))
        val db = DatabaseProvider(JvmSqlDriverFactory(null))
        val auth = AuthRepository(AuthApi(http), SessionTokens(InMemoryTokenStorage()), db)
        return groupDetailViewModel(
            "g1",
            GroupRepository(GroupApi(http), db),
            ExpenseRepository(ExpenseApi(http), db, Outbox(db)),
            auth,
            db,
            http,
        )
    }

    @Test
    fun loadsTheGroupFromTheServer() = runTest {
        val vm = viewModel { HttpStatusCode.OK to AppJson.encodeToString(Group.serializer(), group) }
        assertEquals("Flat 4B", vm.state.first { it.group != null }.group!!.name)
    }

    @Test
    fun deletedGroupsAreReportedAsUnavailable() = runTest {
        val vm = viewModel { HttpStatusCode.NotFound to """{"code":"not_found","message":"Gone"}""" }
        assertEquals(true, vm.state.first { !it.refreshing }.unavailable)
    }

    @Test
    fun offlineWithNothingCachedOffersRetry() = runTest {
        val vm = viewModel { null }
        assertEquals(AppError.Network.message, vm.state.first { !it.refreshing }.loadError)
    }

    @Test
    fun membersTabLabelsYouOwnerAndPlaceholders() = runComposeUiTest {
        var tab = GroupTab.Expenses
        setContent {
            RoomSplitsTheme {
                GroupDetailContent(
                    state = GroupDetailState("g1", group = group, currentUserId = "u1", tab = GroupTab.Members),
                    onIntent = { if (it is GroupDetailIntent.SelectTab) tab = it.tab },
                    onBack = {},
                    onEdit = {},
                    onAddExpense = {},
                    snackbarHostState = SnackbarHostState(),
                )
            }
        }
        onNodeWithText("Asha Mehta (you)").assertExists()
        onNodeWithText("Owner").assertExists()
        onNodeWithText("Not joined yet").assertExists()
        onNodeWithText("Home · 3 people · INR").assertExists()
        onNodeWithText("Balances").performClick()
        assertEquals(GroupTab.Balances, tab)
    }
}
