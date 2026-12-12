package com.roomsplits.app.ui.screens.activity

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
import com.roomsplits.app.data.remote.ActivityApi
import com.roomsplits.app.data.remote.AppConfig
import com.roomsplits.app.data.remote.AuthApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.ActivityRepository
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.api.AppJson
import com.roomsplits.shared.model.Activity
import com.roomsplits.shared.model.ActivityDetails
import com.roomsplits.shared.model.ActivityPage
import com.roomsplits.shared.model.ActivityType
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
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
class ActivityTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val now = Clock.System.now()

    private fun item(
        id: String,
        type: ActivityType,
        actor: String = "u2",
        details: ActivityDetails = ActivityDetails(),
        minutesAgo: Int = 0,
    ) = Activity(
        id, "g1", "Flat 4B", actor,
        if (actor ==
            "u1"
        ) {
            "Asha"
        } else {
            "Rahul"
        },
        type, "e-$id", details, now - minutesAgo.minutes,
    )

    @Test
    fun everyKindOfActivityReadsNaturally() {
        val dinner = ActivityDetails(description = "Dinner", amount = 60000, currency = "INR")
        val pay = ActivityDetails(amount = 30000, currency = "INR", memberName = "Rahul", otherMemberName = "Asha")
        val who = ActivityDetails(memberName = "Meera")
        val expected = mapOf(
            item("1", ActivityType.EXPENSE_ADDED, details = dinner) to "Rahul added “Dinner” in Flat 4B",
            item("2", ActivityType.EXPENSE_ADDED, actor = "u1", details = dinner) to "You added “Dinner” in Flat 4B",
            item("3", ActivityType.EXPENSE_UPDATED, details = dinner) to "Rahul updated “Dinner” in Flat 4B",
            item("4", ActivityType.EXPENSE_DELETED, details = dinner) to "Rahul deleted “Dinner” from Flat 4B",
            item("5", ActivityType.EXPENSE_RESTORED, details = dinner) to "Rahul restored “Dinner” in Flat 4B",
            item("6", ActivityType.PAYMENT_ADDED, details = pay) to "Rahul paid Asha in Flat 4B",
            item("7", ActivityType.PAYMENT_DELETED, details = pay) to
                "Rahul deleted a payment from Rahul to Asha in Flat 4B",
            item("8", ActivityType.GROUP_CREATED, actor = "u1") to "You created Flat 4B",
            item("9", ActivityType.GROUP_UPDATED) to "Rahul updated the settings of Flat 4B",
            item("10", ActivityType.MEMBER_ADDED, details = who) to "Rahul added Meera to Flat 4B",
            item("11", ActivityType.MEMBER_REMOVED, details = who) to "Rahul removed Meera from Flat 4B",
            item("12", ActivityType.MEMBER_JOINED) to "Rahul joined Flat 4B",
            item("13", ActivityType.MEMBER_LEFT) to "Rahul left Flat 4B",
        )
        expected.forEach { (activity, sentence) -> assertEquals(sentence, activity.sentence(myUserId = "u1")) }
        assertEquals("₹600.00", item("x", ActivityType.EXPENSE_ADDED, details = dinner).amountText())
        assertTrue(item("x", ActivityType.EXPENSE_ADDED).opensExpense)
        assertFalse(item("x", ActivityType.EXPENSE_DELETED).opensExpense, "A deleted expense opens its group")
    }

    private var online = true
    private val pages = mutableListOf<String?>()

    private fun repository(db: DatabaseProvider): ActivityRepository {
        val first =
            ActivityPage(
                listOf(item("a", ActivityType.EXPENSE_ADDED), item("b", ActivityType.MEMBER_JOINED, minutesAgo = 5)),
                "cursor-1",
            )
        val second = ActivityPage(listOf(item("c", ActivityType.GROUP_CREATED, minutesAgo = 9)))
        val engine = MockEngine { request ->
            if (!online) throw IOException("offline")
            val before = request.url.parameters["before"]
            pages += before
            val page = if (before == null) first else second
            respond(
                AppJson.encodeToString(ActivityPage.serializer(), page),
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        return ActivityRepository(ActivityApi(createHttpClient(engine, AppConfig("https://api.test", false))), db)
    }

    @Test
    fun theFeedLoadsPageByPageAndKeepsTheCache() = runTest {
        val db = DatabaseProvider(JvmSqlDriverFactory(null))
        val repo = repository(db)
        val auth = AuthRepository(
            AuthApi(createHttpClient(MockEngine { throw IOException() }, AppConfig("https://api.test", false))),
            SessionTokens(InMemoryTokenStorage()),
            db,
        )
        val vm = ActivityViewModel(repo, auth)
        val loaded = vm.state.first { it.items.size == 2 && !it.refreshing }
        assertTrue(loaded.hasMore)

        vm.onIntent(ActivityIntent.LoadMore)
        val all = vm.state.first { it.items.size == 3 && !it.loadingMore }
        assertEquals(listOf("a", "b", "c"), all.items.map { it.id })
        assertFalse(all.hasMore)
        assertEquals(listOf(null, "cursor-1"), pages)

        // Offline, the saved feed is still there. The automatic refresh stays quiet because there's
        // something to show; pulling to refresh explains why it isn't fresh.
        online = false
        val reopened = ActivityViewModel(repo, auth)
        reopened.onIntent(ActivityIntent.Refresh)
        assertEquals(ActivityEffect.ShowMessage("You're offline. Showing saved activity."), reopened.effects.first())
        assertEquals(3, reopened.state.value.items.size)
    }

    @Test
    fun feedGroupsByDayAndOpensWhatWasTapped() {
        val opened = mutableListOf<Activity>()
        val dinner = item("a", ActivityType.EXPENSE_ADDED, details = ActivityDetails("Dinner", 60000, "INR"))
        runComposeUiTest {
            setContent {
                RoomSplitsTheme {
                    ActivityContent(ActivityState(listOf(dinner), myUserId = "u1", loading = false), {
                    }, { opened += it }, SnackbarHostState())
                }
            }
            onNodeWithText("Today").assertExists()
            onNodeWithContentDescription("Rahul added “Dinner” in Flat 4B", substring = true).performClick()
        }
        assertEquals(listOf(dinner), opened)
    }

    @Test
    fun anEmptyFeedSaysWhatWillAppear() = runComposeUiTest {
        setContent { RoomSplitsTheme { ActivityContent(ActivityState(loading = false), {}, {}, SnackbarHostState()) } }
        onNodeWithText("Nothing yet").assertExists()
    }
}
