package com.roomsplits.app

import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.SettlementRepository
import com.roomsplits.app.domain.GetGroupBalances
import com.roomsplits.app.domain.GetOverallBalances
import com.roomsplits.app.ui.screens.groups.GroupDetailViewModel
import com.roomsplits.app.ui.screens.groups.GroupsViewModel

/** View models wired the way Koin wires them, for tests that build their own repositories. */
fun groupDetailViewModel(
    groupId: String,
    groups: GroupRepository,
    expenses: ExpenseRepository,
    auth: AuthRepository,
    db: DatabaseProvider,
) = GroupDetailViewModel(groupId, groups, expenses, auth, GetGroupBalances(groups, expenses, SettlementRepository(db)))

fun groupsViewModel(groups: GroupRepository, expenses: ExpenseRepository, auth: AuthRepository, db: DatabaseProvider) =
    GroupsViewModel(groups, expenses, GetOverallBalances(groups, expenses, SettlementRepository(db), auth))
