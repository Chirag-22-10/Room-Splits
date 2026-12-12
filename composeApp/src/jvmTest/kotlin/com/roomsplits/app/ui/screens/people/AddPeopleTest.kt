package com.roomsplits.app.ui.screens.people

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.lifecycle.viewModelScope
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
import com.roomsplits.app.domain.GetFriends
import com.roomsplits.app.domain.GetOverallBalances
import com.roomsplits.app.platform.PickedContact
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AddMemberRequest
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.MemberRole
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
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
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
class AddPeopleTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    /** View models keep watching the database; stop them before the test dispatcher is reset. */
    private val created = mutableListOf<AddPeopleViewModel>()

    @AfterTest
    fun tearDown() {
        runBlocking { created.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    private val t = Instant.fromEpochSeconds(0)
    private val asha = Member("m1", "u1", "Asha", "asha@example.com", MemberRole.OWNER, t)
    private var flat = Group("g1", "Flat", GroupType.HOME, "INR", true, "u1", t, t, listOf(asha))

    /** Another group, where Asha already splits with Rahul. */
    private val trip = Group(
        "g2", "Goa", GroupType.TRIP, "INR", true, "u1", t, t,
        listOf(asha.copy(id = "t1"), Member("t2", "u2", "Rahul", "rahul@example.com", joinedAt = t)),
    )
    private val posted = mutableListOf<AddMemberRequest>()

    private suspend fun viewModel(groupId: String? = "g1"): AddPeopleViewModel {
        val engine = MockEngine { request ->
            val json = headersOf(HttpHeaders.ContentType, "application/json")
            if (request.method == HttpMethod.Post) {
                val body = AppJson.decodeFromString(AddMemberRequest.serializer(), (request.body as TextContent).text)
                if (body.email == "taken@example.com") {
                    return@MockEngine respond(
                        """{"code":"conflict","message":"Taken is already in this group."}""",
                        HttpStatusCode.Conflict,
                        json,
                    )
                }
                posted += body
                val added = Member(
                    "n${posted.size}",
                    if (body.email ==
                        "rahul@example.com"
                    ) {
                        "u2"
                    } else {
                        null
                    },
                    body.name ?: "Rahul",
                    body.email,
                    joinedAt = t,
                )
                flat = flat.copy(members = flat.members + added)
                respond(AppJson.encodeToString(Group.serializer(), flat), HttpStatusCode.Created, json)
            } else {
                respond("""{"code":"internal","message":"x"}""", HttpStatusCode.ServiceUnavailable, json)
            }
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", false))
        val db = DatabaseProvider(JvmSqlDriverFactory(null))
        listOf(flat, trip).forEach {
            db.get().groupQueries.upsert(it.id, 0, 0, AppJson.encodeToString(Group.serializer(), it))
        }
        val tokens = SessionTokens(InMemoryTokenStorage())
        tokens.set(AuthTokens("a", "r", Instant.fromEpochSeconds(Long.MAX_VALUE / 2000)))
        val auth = AuthRepository(AuthApi(http), tokens, db)
        auth.updateUser(User("u1", "Asha", "asha@example.com", "INR", t))
        auth.restore()
        val groups = GroupRepository(GroupApi(http), db)
        val expenses = ExpenseRepository(ExpenseApi(http), db, Outbox(db))
        val friends =
            GetFriends(
                groups,
                GetOverallBalances(groups, expenses, SettlementRepository(SettlementApi(http), db), auth),
                auth,
            )
        val vm = AddPeopleViewModel(groupId, groups, friends, auth).also(created::add)
        vm.state.first { it.known.isNotEmpty() && (groupId == null || it.group != null) }
        return vm
    }

    @Test
    fun peopleFromOtherGroupsAreSuggestedAndSearchable() = runTest {
        val vm = viewModel()
        assertEquals(listOf("Rahul"), vm.state.value.suggestions.map { it.name })
        vm.onIntent(AddPeopleIntent.QueryChanged("rah"))
        assertEquals(listOf("Rahul"), vm.state.value.suggestions.map { it.name })
        vm.onIntent(AddPeopleIntent.QueryChanged("zzz"))
        assertTrue(vm.state.value.suggestions.isEmpty())
        assertEquals("zzz", vm.state.value.typedCandidate?.name, "Anything typed can be added as someone new")
    }

    @Test
    fun severalPeopleAreAddedAtOnce() = runTest {
        val vm = viewModel()
        vm.onIntent(AddPeopleIntent.Toggle(vm.state.value.suggestions.single()))
        vm.onIntent(AddPeopleIntent.QueryChanged("Priya"))
        vm.onIntent(AddPeopleIntent.Toggle(vm.state.value.typedCandidate!!))
        assertEquals("", vm.state.value.query, "Picking a typed name clears the search for the next one")
        vm.onIntent(AddPeopleIntent.QueryChanged("meera@example.com"))
        vm.onIntent(AddPeopleIntent.Toggle(vm.state.value.typedCandidate!!))
        assertEquals(3, vm.state.value.selected.size)

        vm.onIntent(AddPeopleIntent.Save)
        assertEquals(AddPeopleEffect.Done("3 people added to the group"), vm.effects.first())
        assertEquals(
            listOf(
                AddMemberRequest(email = "rahul@example.com"),
                AddMemberRequest(name = "Priya"),
                AddMemberRequest(name = "meera", email = "meera@example.com"),
            ),
            posted,
            "Rahul is found by his account email; others join by name",
        )
        // Rahul is now in the group, so he's no longer suggested.
        assertTrue(vm.state.first { it.group!!.members.size == 4 }.suggestions.isEmpty())
    }

    @Test
    fun problemsStayNextToThePersonInsteadOfAPopUp() = runTest {
        val vm = viewModel()
        vm.onIntent(AddPeopleIntent.QueryChanged("taken@example.com"))
        vm.onIntent(AddPeopleIntent.Toggle(vm.state.value.typedCandidate!!))
        vm.onIntent(AddPeopleIntent.QueryChanged("Priya"))
        vm.onIntent(AddPeopleIntent.Toggle(vm.state.value.typedCandidate!!))
        vm.onIntent(AddPeopleIntent.Save)
        val state = vm.state.first { !it.saving && it.errors.isNotEmpty() }
        assertEquals(listOf("taken"), state.selected.map { it.name }, "Only the one that failed stays selected")
        assertEquals("Taken is already in this group.", state.errors.values.single())
        assertEquals(listOf(AddMemberRequest(name = "Priya")), posted)
    }

    @Test
    fun addingAFriendOpensThem() = runTest {
        val vm = viewModel(groupId = null)
        assertTrue(vm.state.value.isFriendMode)
        vm.onIntent(AddPeopleIntent.Toggle(vm.state.value.suggestions.single()))
        vm.onIntent(AddPeopleIntent.Save)
        // The fake server answers /friends with the flat; what matters is the request and the effect shape.
        val effect = vm.effects.first()
        assertTrue(effect is AddPeopleEffect.Done, effect.toString())
    }

    @Test
    fun theScreenIsAFullPageNotAPopUp() = runComposeUiTest {
        val rahul = Candidate("u2", "Rahul", "rahul@example.com", onRoomSplits = true, source = Candidate.Source.People)
        val state =
            AddPeopleState(
                groupId = "g1",
                group = flat,
                known = listOf(rahul),
                selected = listOf(Candidate("new:priya", "Priya")),
            )
        setContent { RoomSplitsTheme { AddPeopleContent(state, {}, {}, SnackbarHostState()) } }
        onNodeWithText("Add people").assertExists()
        onNodeWithText("Add (1)").assertExists()
        onNodeWithText("People you split with").assertExists()
        onNodeWithText("Rahul").assertExists()
        onNodeWithContentDescription("Remove Priya").assertExists()
        onNodeWithText("Invite with a link").assertExists()
    }

    // Contacts (#110)

    @Test
    fun pickedContactsArePreselectedAndNotListedTwice() = runTest {
        val vm = viewModel()
        val picked = listOf(
            PickedContact("c1", "Rahul V", "Rahul@Example.com"), // same person as the suggestion, by email
            PickedContact("c2", "Meera", phone = "+91 98765 43210"),
        ).map { it.toCandidate() }
        vm.onIntent(AddPeopleIntent.ContactsPicked(picked))
        assertEquals(listOf("Rahul V", "Meera"), vm.state.value.selected.map { it.name })
        assertTrue(vm.state.value.suggestions.isEmpty(), "Rahul is already selected through his contact")

        vm.onIntent(AddPeopleIntent.Save)
        assertEquals(
            AddPeopleEffect.Done("2 people added to the group. Share the invite link with Meera so they can join."),
            vm.effects.first(),
        )
        assertEquals(
            listOf(AddMemberRequest(name = "Rahul V", email = "rahul@example.com"), AddMemberRequest(name = "Meera")),
            posted,
        )
    }

    @Test
    fun theContactsButtonShowsWhereThereIsAPicker() = runComposeUiTest {
        val state = AddPeopleState(groupId = "g1", group = flat)
        setContent {
            RoomSplitsTheme {
                AddPeopleContent(state, {}, {}, SnackbarHostState(), contactsButton = {
                    com.roomsplits.app.ui.components.SecondaryButton("Choose from contacts", onClick = {})
                })
            }
        }
        onNodeWithText("Choose from contacts").assertExists()
    }
}
