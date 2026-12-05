package com.roomsplits.app

import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.remote.RatesApi
import com.roomsplits.app.data.remote.SettlementApi
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.RatesRepository
import com.roomsplits.app.data.repository.SettlementRepository
import com.roomsplits.app.domain.GetGroupBalances
import com.roomsplits.app.domain.GetOverallBalances
import com.roomsplits.app.domain.RefreshEverything
import com.roomsplits.app.ui.screens.groups.GroupDetailViewModel
import com.roomsplits.app.ui.screens.groups.GroupsViewModel
import io.ktor.client.HttpClient

/** View models wired the way Koin wires them, for tests that build their own repositories. */
fun groupDetailViewModel(
    groupId: String,
    groups: GroupRepository,
    expenses: ExpenseRepository,
    auth: AuthRepository,
    db: DatabaseProvider,
    http: HttpClient,
): GroupDetailViewModel {
    val settlements = SettlementRepository(SettlementApi(http), db)
    return GroupDetailViewModel(
        groupId,
        groups,
        expenses,
        auth,
        GetGroupBalances(groups, expenses, settlements),
        settlements,
        RatesRepository(RatesApi(http), db),
    )
}

fun groupsViewModel(
    groups: GroupRepository,
    expenses: ExpenseRepository,
    auth: AuthRepository,
    db: DatabaseProvider,
    http: HttpClient,
): GroupsViewModel {
    val settlements = SettlementRepository(SettlementApi(http), db)
    return GroupsViewModel(
        groups,
        RefreshEverything(groups, expenses, settlements),
        GetOverallBalances(groups, expenses, settlements, auth),
        RatesRepository(RatesApi(http), db),
        auth,
    )
}
