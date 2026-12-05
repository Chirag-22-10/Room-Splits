package com.roomsplits.app.ui.screens.groups

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.ExperimentalTestApi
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
import com.roomsplits.app.data.sync.Outbox
import com.roomsplits.app.groupDetailViewModel
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AddMemberRequest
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
import io.ktor.http.content.TextContent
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
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class MemberManagementTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val now = Instant.fromEpochSeconds(0)
    private val owner = Member("m1", "u1", "Asha Mehta", "asha@example.com", MemberRole.OWNER, now)
    private val rahul = Member("m2", "u2", "Rahul Verma", "rahul@example.com", MemberRole.MEMBER, now)
    private var server = Group("g1", "Flat", GroupType.HOME, "INR", true, "u1", now, now, listOf(owner, rahul))
    private val calls = mutableListOf<String>()

    private suspend fun viewModel(): GroupDetailViewModel {
        val engine = MockEngine { request ->
            calls += "${request.method.value} ${request.url.encodedPath}"
            when (request.method) {
                HttpMethod.Post -> {
                    val body = AppJson.decodeFromString(
                        AddMemberRequest.serializer(),
                        (request.body as TextContent).text,
                    )
                    server = server.copy(members = server.members + Member("m3", null, body.name!!, joinedAt = now))
                }

                HttpMethod.Delete ->
                    server =
                        server.copy(members = server.members.filterNot { request.url.encodedPath.endsWith(it.id) })

                else -> Unit
            }
            respond(
                AppJson.encodeToString(Group.serializer(), server),
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", false))
        val db = DatabaseProvider(JvmSqlDriverFactory(null))
        val vm =
            groupDetailViewModel(
                "g1",
                GroupRepository(GroupApi(http), db),
                ExpenseRepository(ExpenseApi(http), db, Outbox(db)),
                AuthRepository(AuthApi(http), SessionTokens(InMemoryTokenStorage()), db),
                db,
                http,
            )
        vm.state.first { it.group != null && !it.refreshing }
        calls.clear()
        return vm
    }

    @Test
    fun addingAPlaceholderClosesTheDialogAndUpdatesTheGroup() = runTest {
        val vm = viewModel()
        vm.onIntent(GroupDetailIntent.OpenAddMember)
        vm.onIntent(GroupDetailIntent.AddMemberNameChanged("Priya"))
        vm.onIntent(GroupDetailIntent.SubmitAddMember)

        assertEquals(GroupDetailEffect.ShowMessage("Priya added to the group"), vm.effects.first())
        val state = vm.state.first { it.addMember == null }
        assertEquals(
            listOf("Asha Mehta", "Rahul Verma", "Priya"),
            vm.state.first {
                it.group!!.members.size == 3
            }.group!!.members.map { it.name },
        )
        assertNull(state.addMember)
        assertEquals(listOf("POST /groups/g1/members"), calls)
    }

    @Test
    fun invalidEmailStaysInTheDialog() = runTest {
        val vm = viewModel()
        vm.onIntent(GroupDetailIntent.OpenAddMember)
        vm.onIntent(GroupDetailIntent.AddMemberEmailChanged("not-an-email"))
        vm.onIntent(GroupDetailIntent.SubmitAddMember)

        val form = vm.state.first { it.addMember?.saving == false && it.addMember.emailError != null }.addMember!!
        assertEquals("Enter a valid email, like name@example.com.", form.emailError)
        assertTrue(calls.isEmpty())
    }

    @Test
    fun removingAsksFirstThenRemoves() = runTest {
        val vm = viewModel()
        vm.onIntent(GroupDetailIntent.AskRemoveMember(rahul))
        assertEquals(rahul, vm.state.value.confirmRemove)
        assertTrue(calls.isEmpty(), "Nothing happens until confirmed")

        vm.onIntent(GroupDetailIntent.ConfirmRemoveMember)
        assertEquals(GroupDetailEffect.ShowMessage("Rahul Verma was removed"), vm.effects.first())
        assertEquals(listOf("DELETE /groups/g1/members/m2"), calls)
        assertEquals(
            listOf("Asha Mehta"),
            vm.state.first {
                it.group!!.members.size == 1
            }.group!!.members.map { it.name },
        )
    }

    @Test
    fun ownerHasNoRemoveButton() = runComposeUiTest {
        setContent {
            RoomSplitsTheme {
                GroupDetailContent(
                    state = GroupDetailState("g1", group = server, currentUserId = "u1", tab = GroupTab.Members),
                    onIntent = {},
                    onBack = {},
                    onEdit = {},
                    onAddExpense = {},
                    snackbarHostState = SnackbarHostState(),
                )
            }
        }
        onNodeWithContentDescription("Remove Rahul Verma").assertExists()
        onNodeWithContentDescription("Remove Asha Mehta").assertDoesNotExist()
        onNodeWithText("Add people").assertExists()
    }
}
