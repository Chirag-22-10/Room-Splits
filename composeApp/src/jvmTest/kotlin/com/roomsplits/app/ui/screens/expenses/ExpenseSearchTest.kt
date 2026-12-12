package com.roomsplits.app.ui.screens.expenses

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.roomsplits.app.data.repository.LocalExpense
import com.roomsplits.app.data.repository.SyncState
import com.roomsplits.app.ui.screens.groups.GroupDetailContent
import com.roomsplits.app.ui.screens.groups.GroupDetailIntent
import com.roomsplits.app.ui.screens.groups.GroupDetailState
import com.roomsplits.app.ui.theme.RoomSplitsTheme
import com.roomsplits.shared.model.Expense
import com.roomsplits.shared.model.ExpenseCategory
import com.roomsplits.shared.model.ExpenseSplit
import com.roomsplits.shared.model.Group
import com.roomsplits.shared.model.GroupType
import com.roomsplits.shared.model.Member
import com.roomsplits.shared.model.Payment
import com.roomsplits.shared.model.Settlement
import com.roomsplits.shared.split.SplitMode
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class ExpenseSearchTest {
    private val t = Instant.fromEpochSeconds(0)
    private val today = LocalDate(2026, 12, 12)
    private val group = Group(
        "g1", "Flat", GroupType.HOME, "INR", true, "u1", t, t,
        listOf(
            Member("a", "u1", "Asha", joinedAt = t),
            Member("r", "u2", "Rahul", joinedAt = t),
            Member("m", null, "Meera", joinedAt = t),
        ),
    )

    private fun expense(
        id: String,
        description: String,
        amount: Long,
        payer: String,
        among: List<String>,
        date: LocalDate,
        category: ExpenseCategory,
        notes: String? = null,
    ) = Expense(
        id, "g1", description, amount, "INR", date, SplitMode.EQUAL, listOf(Payment(payer, amount)),
        among.map { ExpenseSplit(it, 0, amount / among.size) }, notes = notes, category = category,
        createdBy = "u1", createdAt = t, updatedAt = t,
    )

    private val rent =
        expense(
            "rent",
            "Rent — December",
            4_500_000,
            "a",
            listOf("a", "r", "m"),
            LocalDate(2026, 12, 1),
            ExpenseCategory.RENT,
        )
    private val dinner =
        expense(
            "dinner",
            "Friday dinner",
            240_000,
            "r",
            listOf("a", "r"),
            LocalDate(2026, 12, 6),
            ExpenseCategory.DINING,
            notes = "Biryani place",
        )
    private val taxi =
        expense("taxi", "Uber to airport", 64_000, "m", listOf("m"), LocalDate(2026, 9, 20), ExpenseCategory.TRANSPORT)
    private val all = listOf(rent, dinner, taxi)
    private val payment =
        Settlement(
            "s1", "g1", "r", "a", 300_00, "INR",
            LocalDate(
                2026,
                12,
                8,
            ),
            note = "UPI", createdBy = "u2", createdAt = t, updatedAt = t,
        )

    private fun ids(filters: ExpenseFilters) = all.filter { filters.matches(it, group, today) }.map { it.id }

    @Test
    fun searchMatchesWordsAnywhere() {
        assertEquals(listOf("rent"), ids(ExpenseFilters(query = "rent dec")), "Every word, in any order")
        assertEquals(listOf("dinner"), ids(ExpenseFilters(query = "biryani")), "Notes count")
        assertEquals(listOf("dinner"), ids(ExpenseFilters(query = "food")), "So does the category (Food & drink)")
        assertEquals(listOf("taxi"), ids(ExpenseFilters(query = "meera")), "And who paid")
        assertEquals(listOf("dinner"), ids(ExpenseFilters(query = "2400")), "And the amount")
        assertEquals(emptyList(), ids(ExpenseFilters(query = "netflix")))
    }

    @Test
    fun filtersCombine() {
        assertEquals(
            listOf("dinner", "taxi"),
            ids(ExpenseFilters(categories = setOf(ExpenseCategory.DINING, ExpenseCategory.TRANSPORT))),
        )
        assertEquals(listOf("rent", "dinner"), ids(ExpenseFilters(memberId = "a")), "Asha paid or shares in these")
        assertEquals(listOf("rent", "dinner"), ids(ExpenseFilters(dateRange = DateRange.ThisMonth)))
        assertEquals(listOf("rent", "dinner", "taxi"), ids(ExpenseFilters(dateRange = DateRange.LastThreeMonths)))
        assertEquals(
            listOf("dinner"),
            ids(ExpenseFilters(memberId = "r", dateRange = DateRange.Last30Days, query = "friday")),
        )
        assertEquals(
            3,
            ExpenseFilters(
                categories = setOf(ExpenseCategory.RENT),
                memberId = "a",
                dateRange = DateRange.ThisYear,
            ).activeCount,
        )
    }

    @Test
    fun paymentsFollowTheFilters() {
        assertEquals(true, ExpenseFilters(query = "rahul upi").matches(payment, group, today))
        assertEquals(true, ExpenseFilters(memberId = "a").matches(payment, group, today))
        assertEquals(false, ExpenseFilters(memberId = "m").matches(payment, group, today))
        assertEquals(
            false,
            ExpenseFilters(categories = setOf(ExpenseCategory.RENT)).matches(payment, group, today),
            "Payments have no category",
        )
    }

    @Test
    fun resultsUpdateAsYouType() = runComposeUiTest {
        var state by mutableStateOf(
            GroupDetailState(
                "g1",
                group = group,
                currentUserId = "u1",
                expenses = all.map {
                    LocalExpense(it, SyncState.SYNCED)
                },
            ),
        )
        val onIntent: (GroupDetailIntent) -> Unit = { intent ->
            state = when (intent) {
                is GroupDetailIntent.SearchChanged -> state.copy(filters = state.filters.copy(query = intent.query))
                GroupDetailIntent.ClearFilters -> state.copy(filters = ExpenseFilters())
                else -> state
            }
        }
        setContent { RoomSplitsTheme { GroupDetailContent(state, onIntent, {}, {}, {}, SnackbarHostState()) } }
        onNodeWithContentDescription("Uber to airport", substring = true).assertExists()
        onNodeWithText("Search expenses").performTextInput("rent")
        onNodeWithContentDescription("Rent — December", substring = true).assertExists()
        onNodeWithContentDescription("Uber to airport", substring = true).assertDoesNotExist()
        onNodeWithContentDescription("Clear search").performClick()
        onNodeWithContentDescription("Uber to airport", substring = true).assertExists()

        onNodeWithText("Search expenses").performTextInput("netflix")
        onNodeWithText("No matches").assertExists()
        onNodeWithText("Clear search and filters").performClick()
        onNodeWithContentDescription("Friday dinner", substring = true).assertExists()
    }
}
