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
import kotlin.test.Test
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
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
}
