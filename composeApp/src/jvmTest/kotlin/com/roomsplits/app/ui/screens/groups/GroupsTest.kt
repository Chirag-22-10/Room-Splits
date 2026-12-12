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
import com.roomsplits.app.groupsViewModel
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class GroupsTest {
    private val now = Instant.fromEpochSeconds(0)
    private fun group(id: String, name: String, people: Int) = Group(
        id = id,
        name = name,
        type = GroupType.TRIP,
        currency = "INR",
        createdBy = "u1",
        createdAt = now,
        updatedAt = now,
        members = List(people) { Member("m$it", "u$it", "Person $it", joinedAt = now) },
    )

    @Test
    fun emptyStateOffersToCreateAGroup() = runComposeUiTest {
        var created = false
        setContent {
            RoomSplitsTheme {
                GroupsContent(GroupsState(loading = false), {}, {}, { created = true }, SnackbarHostState())
            }
        }
        onNodeWithText("No groups yet").assertExists()
        onNodeWithText("Create a group").performClick()
        assertEquals(true, created)
    }

    @Test
    fun listShowsGroupsAndOpensThem() = runComposeUiTest {
        var opened: String? = null
        val groups = listOf(group("a", "Goa trip", 6), group("b", "Solo budget", 1))
        setContent {
            RoomSplitsTheme {
                GroupsContent(
                    state = GroupsState(groups = groups, loading = false),
                    onIntent = {},
                    onOpenGroup = { opened = it },
                    onCreateGroup = {},
                    snackbarHostState = SnackbarHostState(),
                )
            }
        }
        onNodeWithText("6 people · INR").assertExists()
        onNodeWithText("Just you · INR").assertExists()
        onNodeWithText("New group", substring = false, ignoreCase = false, useUnmergedTree = true).assertExists()
        onNodeWithText("Goa trip").performClick()
        assertEquals("a", opened)
    }

    @Test
    fun offlineWithNothingCachedExplainsWhy() = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        try {
            val http =
                createHttpClient(MockEngine { throw IOException("offline") }, AppConfig("https://api.test", false))
            val db = DatabaseProvider(JvmSqlDriverFactory(null))
            val vm = groupsViewModel(
                GroupRepository(GroupApi(http), db),
                ExpenseRepository(ExpenseApi(http), db, Outbox(db)),
                AuthRepository(AuthApi(http), SessionTokens(InMemoryTokenStorage()), db),
                db,
                http,
            )
            // Nothing saved and no connection: an error state with "Try again", not an empty "No groups yet".
            val error = vm.state.first { it.loadError != null }.loadError!!
            assertEquals(true, error.offline)
            assertEquals(emptyList(), vm.state.value.groups)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
