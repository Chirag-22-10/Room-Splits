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
import com.roomsplits.app.data.remote.GroupApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthResponse
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.api.CreateGroupRequest
import com.roomsplits.shared.api.UpdateGroupRequest
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.User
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
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class GroupEditorTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val now = Instant.fromEpochSeconds(0)
    private val user = User("u1", "Asha", "asha@example.com", "USD", now)
    private val existing = Group(
        id = "g1",
        name = "Flat",
        type = GroupType.HOME,
        currency = "INR",
        createdBy = "u1",
        createdAt = now,
        updatedAt = now,
        members = listOf(Member("m1", "u1", "Asha", joinedAt = now)),
    )
    private val creates = mutableListOf<CreateGroupRequest>()
    private val updates = mutableListOf<UpdateGroupRequest>()

    private suspend fun setUpRepos(): Pair<GroupRepository, AuthRepository> {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val body = (request.body as? TextContent)?.text
            when {
                path == "/auth/login" -> respond(
                    AppJson.encodeToString(
                        AuthResponse.serializer(),
                        AuthResponse(user, AuthTokens("a", "r", Instant.fromEpochSeconds(4_000_000_000))),
                    ),
                    HttpStatusCode.OK,
                    json,
                )

                path == "/groups" && request.method == HttpMethod.Get ->
                    respond("[" + AppJson.encodeToString(Group.serializer(), existing) + "]", HttpStatusCode.OK, json)

                path == "/groups" && request.method == HttpMethod.Post -> {
                    val create = AppJson.decodeFromString(CreateGroupRequest.serializer(), body!!)
                    creates += create
                    val created = existing.copy(
                        id = create.id,
                        name = create.name,
                        type = create.type,
                        currency = create.currency,
                    )
                    respond(AppJson.encodeToString(Group.serializer(), created), HttpStatusCode.Created, json)
                }

                request.method == HttpMethod.Patch -> {
                    val update = AppJson.decodeFromString(UpdateGroupRequest.serializer(), body!!)
                    updates += update
                    val updated = existing.copy(
                        name = update.name ?: existing.name,
                        simplifyDebts =
                        update.simplifyDebts ?: true,
                    )
                    respond(AppJson.encodeToString(Group.serializer(), updated), HttpStatusCode.OK, json)
                }

                else -> error("Unexpected $path")
            }
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", false))
        val db = DatabaseProvider(JvmSqlDriverFactory(null))
        val auth = AuthRepository(AuthApi(http), SessionTokens(InMemoryTokenStorage()), db)
        auth.login("asha@example.com", "splitwise1")
        val groups = GroupRepository(GroupApi(http), db)
        groups.refresh()
        return groups to auth
    }

    @Test
    fun newGroupDefaultsToTheUsersCurrencyAndOpensAfterCreating() = runTest {
        val (groups, auth) = setUpRepos()
        val vm = GroupEditorViewModel(null, groups, auth)
        assertEquals("USD", vm.state.value.currency)

        vm.onIntent(GroupEditorIntent.NameChanged("Goa trip"))
        vm.onIntent(GroupEditorIntent.TypeChanged(GroupType.TRIP))
        vm.onIntent(GroupEditorIntent.Save)

        val effect = vm.effects.first() as GroupEditorEffect.Created
        assertEquals(listOf("Goa trip"), creates.map { it.name })
        assertEquals(GroupType.TRIP, creates.single().type)
        assertEquals(creates.single().id, effect.groupId)
    }

    @Test
    fun blankNameIsCaughtBeforeTheServer() = runTest {
        val (groups, auth) = setUpRepos()
        val vm = GroupEditorViewModel(null, groups, auth)
        vm.onIntent(GroupEditorIntent.Save)
        assertEquals("Give the group a name.", vm.state.first { !it.saving }.nameError)
        assertTrue(creates.isEmpty())
    }

    @Test
    fun editingLoadsTheGroupAndSendsOnlyChanges() = runTest {
        val (groups, auth) = setUpRepos()
        val vm = GroupEditorViewModel("g1", groups, auth)
        val loaded = vm.state.first { it.original != null }
        assertEquals("Flat", loaded.name)
        assertEquals("INR", loaded.currency)

        vm.onIntent(GroupEditorIntent.SimplifyDebtsChanged(false))
        vm.onIntent(GroupEditorIntent.Save)

        assertEquals(GroupEditorEffect.Updated, vm.effects.first())
        assertEquals(listOf(UpdateGroupRequest(simplifyDebts = false)), updates)
    }

    @Test
    fun simplifyDebtsOnlyShowsWhenEditing() = runComposeUiTest {
        setContent { RoomSplitsTheme { GroupEditorContent(GroupEditorState(), {}, {}) } }
        onNodeWithText("Create group").assertExists()
        onNodeWithText("Simplify debts").assertDoesNotExist()

        setContent { RoomSplitsTheme { GroupEditorContent(GroupEditorState(groupId = "g1"), {}, {}) } }
        onNodeWithText("Simplify debts").assertExists()
        onNodeWithText("Save changes").assertExists()
    }
}
