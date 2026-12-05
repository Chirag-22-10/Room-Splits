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
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.sync.Outbox
import com.roomsplits.app.groupDetailViewModel
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.GroupInvite
import com.roomsplits.shared.api.InvitePreview
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import io.ktor.client.HttpClient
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
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class InviteFlowTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val now = Instant.fromEpochSeconds(0)
    private val group =
        Group(
            "g1", "Flat 4B", GroupType.HOME, "INR", true, "u1", now, now,
            listOf(
                Member("m1", "u1", "Asha", joinedAt = now),
            ),
        )
    private val preview = InvitePreview("K7QF2M9X", "Flat 4B", GroupType.HOME, 3, "Asha Mehta", alreadyMember = false)
    private val calls = mutableListOf<String>()
    private lateinit var db: DatabaseProvider
    private lateinit var expenses: ExpenseRepository
    private lateinit var http: HttpClient

    private fun repos(): Pair<GroupRepository, AuthRepository> {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            calls += "${request.method.value} $path"
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            when {
                path == "/invites/K7QF2M9X" -> respond(
                    AppJson.encodeToString(InvitePreview.serializer(), preview),
                    HttpStatusCode.OK,
                    json,
                )

                path == "/invites/K7QF2M9X/accept" -> respond(
                    AppJson.encodeToString(Group.serializer(), group),
                    HttpStatusCode.OK,
                    json,
                )

                path.startsWith(
                    "/invites/",
                ) -> respond(
                    """{"code":"not_found","message":"This invite has expired."}""",
                    HttpStatusCode.NotFound,
                    json,
                )

                path == "/groups/g1/invites" && request.method == HttpMethod.Post -> respond(
                    AppJson.encodeToString(
                        GroupInvite.serializer(),
                        GroupInvite("K7QF2M9X", "https://roomsplits.app/join/K7QF2M9X", now),
                    ),
                    HttpStatusCode.Created,
                    json,
                )

                else -> respond(AppJson.encodeToString(Group.serializer(), group), HttpStatusCode.OK, json)
            }
        }
        http = createHttpClient(engine, AppConfig("https://api.test", false))
        db = DatabaseProvider(JvmSqlDriverFactory(null))
        expenses = ExpenseRepository(ExpenseApi(http), db, Outbox(db))
        return GroupRepository(GroupApi(http), db) to
            AuthRepository(AuthApi(http), SessionTokens(InMemoryTokenStorage()), db)
    }

    @Test
    fun linkOpensWithThePreviewLoaded() = runTest {
        val (groups, _) = repos()
        val vm = JoinGroupViewModel("K7QF2M9X", groups)
        val state = vm.state.first { it.preview != null }
        assertEquals("K7QF-2M9X", state.code)
        assertEquals("Flat 4B", state.preview!!.groupName)
    }

    @Test
    fun joiningCachesTheGroupAndOpensIt() = runTest {
        val (groups, _) = repos()
        val vm = JoinGroupViewModel(null, groups)
        vm.onIntent(JoinGroupIntent.CodeChanged("k7qf-2m9x"))
        vm.onIntent(JoinGroupIntent.Lookup)
        vm.state.first { it.preview != null }
        vm.onIntent(JoinGroupIntent.Join)

        assertEquals(JoinGroupEffect.OpenGroup("g1"), vm.effects.first())
        assertEquals("Flat 4B", groups.observeGroup("g1").first()?.name)
    }

    @Test
    fun badCodesExplainThemselves() = runTest {
        val (groups, _) = repos()
        val vm = JoinGroupViewModel(null, groups)
        vm.onIntent(JoinGroupIntent.CodeChanged("hello"))
        vm.onIntent(JoinGroupIntent.Lookup)
        assertEquals("That doesn't look like an invite code.", vm.state.first { !it.looking && it.error != null }.error)
        assertTrue(calls.isEmpty(), "Malformed codes never hit the server")

        vm.onIntent(JoinGroupIntent.CodeChanged("ZZZZ-ZZZZ"))
        vm.onIntent(JoinGroupIntent.Lookup)
        assertEquals("This invite has expired.", vm.state.first { !it.looking && it.error != null }.error)
    }

    @Test
    fun groupDetailLoadsAnInviteForTheDialog() = runTest {
        val (groups, auth) = repos()
        val vm = groupDetailViewModel("g1", groups, expenses, auth, db, http)
        vm.state.first { it.group != null && !it.refreshing }
        vm.onIntent(GroupDetailIntent.OpenInvite)
        assertEquals("K7QF2M9X", vm.state.first { it.invite?.invite != null }.invite!!.invite!!.code)
    }

    @Test
    fun previewCardShowsWhoInvitedYou() = runComposeUiTest {
        setContent {
            RoomSplitsTheme { JoinGroupContent(JoinGroupState(code = "K7QF-2M9X", preview = preview), {}, {}) }
        }
        onNodeWithText("Asha Mehta invited you · 3 people").assertExists()
        onNodeWithText("Join Flat 4B").assertExists()
    }
}
