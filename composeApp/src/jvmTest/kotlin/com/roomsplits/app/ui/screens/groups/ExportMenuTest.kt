package com.roomsplits.app.ui.screens.groups

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ExportMenuTest {
    private val t = Instant.fromEpochSeconds(0)
    private val group =
        Group(
            "g1", "Flat 4B", GroupType.HOME, "INR", true, "u1", t, t,
            listOf(
                Member("m1", "u1", "Asha", joinedAt = t),
            ),
        )

    @Test
    fun theGroupMenuOffersCsvExport() = runComposeUiTest {
        setContent {
            RoomSplitsTheme {
                GroupDetailContent(GroupDetailState("g1", group = group, currentUserId = "u1"), {
                }, {}, {}, {}, SnackbarHostState())
            }
        }
        onNodeWithContentDescription("More options").performClick()
        // Building the CSV and handing it to the platform must not fail (the JVM test platform just declines).
        onNodeWithText("Export to CSV").performClick()
        onNodeWithText("Export to CSV").assertDoesNotExist()
    }

    @Test
    fun theSummaryPdfIsFetchedAndHandedOver() = kotlinx.coroutines.test.runTest {
        kotlinx.coroutines.Dispatchers.setMain(kotlinx.coroutines.test.UnconfinedTestDispatcher())
        try {
            var online = true
            val pdf = "%PDF-1.7 test".encodeToByteArray()
            val engine = io.ktor.client.engine.mock.MockEngine { request ->
                if (!online) throw java.io.IOException("offline")
                val json = io.ktor.http.headersOf(io.ktor.http.HttpHeaders.ContentType, "application/json")
                when (request.url.encodedPath) {
                    "/groups/g1/summary.pdf" -> respond(pdf, io.ktor.http.HttpStatusCode.OK)

                    "/groups/g1" -> respond(
                        com.roomsplits.shared.api.AppJson.encodeToString(Group.serializer(), group),
                        io.ktor.http.HttpStatusCode.OK,
                        json,
                    )

                    else -> respond(
                        """{"code":"internal","message":"x"}""",
                        io.ktor.http.HttpStatusCode.ServiceUnavailable,
                        json,
                    )
                }
            }
            val http = com.roomsplits.app.data.remote.createHttpClient(
                engine,
                com.roomsplits.app.data.remote.AppConfig("https://api.test", false),
            )
            val db = com.roomsplits.app.data.db.DatabaseProvider(com.roomsplits.app.data.db.JvmSqlDriverFactory(null))
            val groups = com.roomsplits.app.data.repository.GroupRepository(
                com.roomsplits.app.data.remote.GroupApi(http),
                db,
            )
            val vm = com.roomsplits.app.groupDetailViewModel(
                "g1",
                groups,
                com.roomsplits.app.data.repository.ExpenseRepository(
                    com.roomsplits.app.data.remote.ExpenseApi(http),
                    db,
                    com.roomsplits.app.data.sync.Outbox(db),
                ),
                com.roomsplits.app.data.repository.AuthRepository(
                    com.roomsplits.app.data.remote.AuthApi(http),
                    com.roomsplits.app.data.auth.SessionTokens(com.roomsplits.app.data.auth.InMemoryTokenStorage()),
                    db,
                ),
                db,
                http,
            )
            vm.state.first { it.group != null && !it.refreshing }
            vm.onIntent(GroupDetailIntent.ExportPdf)
            val file = vm.effects.first() as GroupDetailEffect.ExportFile
            assertEquals("flat-4b-summary.pdf", file.name)
            assertEquals("application/pdf", file.mimeType)
            assertTrue(pdf.contentEquals(file.bytes))

            online = false
            vm.onIntent(GroupDetailIntent.ExportPdf)
            assertEquals(
                GroupDetailEffect.ShowMessage("You're offline or the server can't be reached. Try again in a moment."),
                vm.effects.first(),
            )
        } finally {
            kotlinx.coroutines.Dispatchers.resetMain()
        }
    }
}
