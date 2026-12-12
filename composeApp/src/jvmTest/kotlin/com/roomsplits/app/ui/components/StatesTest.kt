package com.roomsplits.app.ui.components

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.roomsplits.app.ui.screens.activity.ActivityContent
import com.roomsplits.app.ui.screens.activity.ActivityIntent
import com.roomsplits.app.ui.screens.activity.ActivityState
import com.roomsplits.app.ui.screens.friends.FriendDetailContent
import com.roomsplits.app.ui.screens.friends.FriendDetailState
import com.roomsplits.app.ui.screens.friends.FriendsContent
import com.roomsplits.app.ui.screens.friends.FriendsState
import com.roomsplits.app.ui.screens.groups.GroupsContent
import com.roomsplits.app.ui.screens.groups.GroupsIntent
import com.roomsplits.app.ui.screens.groups.GroupsState
import com.roomsplits.app.ui.screens.groups.LoadError
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class StatesTest {
    @Test
    fun loadingShowsSkeletonsNotABlankScreen() = runComposeUiTest {
        setContent { RoomSplitsTheme { GroupsContent(GroupsState(loading = true), {}, {}, {}, SnackbarHostState()) } }
        onNodeWithContentDescription("Loading").assertExists()
    }

    @Test
    fun offlineWithNothingSavedOffersTryAgain() {
        val intents = mutableListOf<GroupsIntent>()
        runComposeUiTest {
            setContent {
                RoomSplitsTheme {
                    GroupsContent(
                        GroupsState(loading = false, loadError = LoadError("offline", offline = true)),
                        { intents += it },
                        {},
                        {},
                        SnackbarHostState(),
                    )
                }
            }
            onNodeWithText("You're offline").assertExists()
            onNodeWithText("Your groups will appear here once you're connected.").assertExists()
            onNodeWithText("No groups yet").assertDoesNotExist()
            onNodeWithText("Try again").performClick()
        }
        assertEquals(listOf<GroupsIntent>(GroupsIntent.Refresh), intents)
    }

    @Test
    fun otherErrorsSayWhatHappened() {
        val intents = mutableListOf<ActivityIntent>()
        runComposeUiTest {
            setContent {
                RoomSplitsTheme {
                    ActivityContent(
                        ActivityState(
                            loading = false,
                            loadError = LoadError("The server is having trouble.", offline = false),
                        ),
                        { intents += it },
                        {},
                        SnackbarHostState(),
                    )
                }
            }
            onNodeWithText("Something went wrong").assertExists()
            onNodeWithText("The server is having trouble.").assertExists()
            onNodeWithText("Try again").performClick()
        }
        assertEquals(listOf<ActivityIntent>(ActivityIntent.Refresh), intents)
    }

    @Test
    fun friendsAndUnknownFriendsAreNeverBlank() {
        runComposeUiTest {
            setContent {
                RoomSplitsTheme {
                    FriendsContent(FriendsState(loading = false, loadError = LoadError("x", offline = true)), {
                    }, {}, SnackbarHostState())
                }
            }
            onNodeWithText("The people you split with will appear here once you're connected.").assertExists()
        }
        runComposeUiTest {
            setContent {
                RoomSplitsTheme {
                    FriendDetailContent(FriendDetailState("u9", loaded = true), {
                    }, {}, {}, { _, _ -> }, SnackbarHostState())
                }
            }
            onNodeWithText("Not in your friends").assertExists()
        }
    }
}
