package com.roomsplits.app.ui.screens.expenses

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.roomsplits.app.ui.components.AppTextField
import com.roomsplits.app.ui.components.CategoryTile
import com.roomsplits.app.ui.components.SectionHeader
import com.roomsplits.app.ui.theme.spacing
import com.roomsplits.shared.model.ExpenseCategory
import com.roomsplits.shared.model.Group

/** Search box, filter button with a count, and the active filters as removable chips. */
@Composable
fun ExpenseSearchBar(
    filters: ExpenseFilters,
    group: Group,
    myMemberId: String?,
    onQueryChange: (String) -> Unit,
    onOpenFilters: () -> Unit,
    onRemoveCategory: (ExpenseCategory) -> Unit,
    onClearMember: () -> Unit,
    onClearDate: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppTextField(
                value = filters.query,
                onValueChange = onQueryChange,
                label = "Search expenses",
                leadingIcon = Icons.Outlined.Search,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                trailingContent = if (filters.query.isNotEmpty()) {
                    {
                        IconButton(onClick = {
                            onQueryChange("")
                        }) { Icon(Icons.Outlined.Close, contentDescription = "Clear search") }
                    }
                } else {
                    null
                },
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onOpenFilters, modifier = Modifier.padding(start = MaterialTheme.spacing.xs)) {
                BadgedBox(badge = { if (filters.activeCount > 0) Badge { Text(filters.activeCount.toString()) } }) {
                    Icon(
                        Icons.Outlined.FilterList,
                        contentDescription = if (filters.activeCount >
                            0
                        ) {
                            "Filters, ${filters.activeCount} on"
                        } else {
                            "Filters"
                        },
                    )
                }
            }
        }
        if (filters.activeCount > 0) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm),
            ) {
                filters.dateRange?.let { range -> RemovableChip(range.label, onClearDate) }
                filters.memberId?.let { id ->
                    RemovableChip("Involving ${group.displayName(id, myMemberId)}", onClearMember)
                }
                filters.categories.forEach { category -> RemovableChip(category.label) { onRemoveCategory(category) } }
            }
        }
    }
}

@Composable
private fun RemovableChip(label: String, onRemove: () -> Unit) {
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(label) },
        trailingIcon = { Icon(Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(18.dp)) },
        modifier = Modifier.semantics { contentDescription = "$label. Remove filter" },
    )
}

/** The filter sheet: category, person and date, each a tap away. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExpenseFilterSheet(
    filters: ExpenseFilters,
    group: Group,
    myMemberId: String?,
    onToggleCategory: (ExpenseCategory) -> Unit,
    onMemberChange: (String?) -> Unit,
    onDateChange: (DateRange?) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.padding(horizontal = MaterialTheme.spacing.screen).padding(bottom = MaterialTheme.spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Filter expenses", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onClear, enabled = filters.activeCount > 0) { Text("Clear all") }
            }
            SectionHeader("When")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
                FilterChip(selected = filters.dateRange == null, onClick = {
                    onDateChange(null)
                }, label = { Text("Any time") })
                DateRange.entries.forEach { range ->
                    FilterChip(
                        selected = filters.dateRange == range,
                        onClick = { onDateChange(range.takeIf { filters.dateRange != it }) },
                        label = { Text(range.label) },
                    )
                }
            }
            SectionHeader("Who")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
                FilterChip(selected = filters.memberId == null, onClick = {
                    onMemberChange(null)
                }, label = { Text("Anyone") })
                group.members.forEach { member ->
                    FilterChip(
                        selected = filters.memberId == member.id,
                        onClick = { onMemberChange(member.id.takeIf { filters.memberId != it }) },
                        label = { Text(group.displayName(member.id, myMemberId)) },
                    )
                }
            }
            SectionHeader("Category")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.sm)) {
                ExpenseCategory.entries.forEach { category ->
                    FilterChip(
                        selected = category in filters.categories,
                        onClick = { onToggleCategory(category) },
                        label = { Text(category.label) },
                        leadingIcon = { CategoryTile(category, size = 20.dp) },
                    )
                }
            }
        }
    }
}
