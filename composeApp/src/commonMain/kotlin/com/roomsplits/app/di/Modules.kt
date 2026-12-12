package com.roomsplits.app.di

import com.roomsplits.app.AppViewModel
import com.roomsplits.app.data.auth.SessionTokens
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.remote.ActivityApi
import com.roomsplits.app.data.remote.AuthApi
import com.roomsplits.app.data.remote.ExpenseApi
import com.roomsplits.app.data.remote.GroupApi
import com.roomsplits.app.data.remote.HealthApi
import com.roomsplits.app.data.remote.RatesApi
import com.roomsplits.app.data.remote.SessionAuth
import com.roomsplits.app.data.remote.SettlementApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.remote.platformHttpEngine
import com.roomsplits.app.data.repository.ActivityRepository
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.ExpenseRepository
import com.roomsplits.app.data.repository.GroupRepository
import com.roomsplits.app.data.repository.RatesRepository
import com.roomsplits.app.data.repository.SettlementRepository
import com.roomsplits.app.data.sync.Outbox
import com.roomsplits.app.data.sync.SyncScheduler
import com.roomsplits.app.domain.GetFriends
import com.roomsplits.app.domain.GetGroupBalances
import com.roomsplits.app.domain.GetOverallBalances
import com.roomsplits.app.domain.RefreshEverything
import com.roomsplits.app.ui.screens.account.AccountViewModel
import com.roomsplits.app.ui.screens.activity.ActivityViewModel
import com.roomsplits.app.ui.screens.auth.LoginViewModel
import com.roomsplits.app.ui.screens.auth.SignupViewModel
import com.roomsplits.app.ui.screens.expenses.ExpenseDetailViewModel
import com.roomsplits.app.ui.screens.expenses.ExpenseEditorViewModel
import com.roomsplits.app.ui.screens.friends.FriendDetailViewModel
import com.roomsplits.app.ui.screens.friends.FriendsViewModel
import com.roomsplits.app.ui.screens.groups.GroupDetailViewModel
import com.roomsplits.app.ui.screens.groups.GroupEditorViewModel
import com.roomsplits.app.ui.screens.groups.GroupsViewModel
import com.roomsplits.app.ui.screens.groups.JoinGroupViewModel
import com.roomsplits.app.ui.screens.people.AddPeopleViewModel
import com.roomsplits.app.ui.screens.settle.SettleUpViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Platform-specific bindings: PlatformInfo, AppConfig, SqlDriverFactory, TokenStorage. */
expect val platformModule: Module

val networkModule = module {
    single {
        val scope = this
        createHttpClient(
            engine = platformHttpEngine(),
            config = get(),
            session = SessionAuth(tokens = get(), listener = lazy { scope.get<AuthRepository>() }),
        )
    }
    singleOf(::HealthApi)
    singleOf(::AuthApi)
    singleOf(::GroupApi)
    singleOf(::ExpenseApi)
    singleOf(::SettlementApi)
    singleOf(::ActivityApi)
    singleOf(::RatesApi)
}

val dataModule = module {
    singleOf(::DatabaseProvider)
    singleOf(::SessionTokens)
    singleOf(::AuthRepository)
    singleOf(::GroupRepository)
    singleOf(::Outbox)
    single { ExpenseRepository(get(), get(), get()) }
    single { SyncScheduler(get(), get()) }
    singleOf(::SettlementRepository)
    singleOf(::ActivityRepository)
    single { RatesRepository(get(), get()) }
    singleOf(::GetGroupBalances)
    singleOf(::GetOverallBalances)
    singleOf(::GetFriends)
    singleOf(::RefreshEverything)
}

val viewModelModule = module {
    viewModel { AppViewModel(get(), get()) }
    viewModelOf(::AccountViewModel)
    viewModelOf(::GroupsViewModel)
    viewModelOf(::ActivityViewModel)
    viewModelOf(::FriendsViewModel)
    viewModel { params -> FriendDetailViewModel(params.get(), get(), get(), get()) }
    viewModel { params -> GroupEditorViewModel(params.getOrNull(), get(), get()) }
    viewModel { params -> GroupDetailViewModel(params.get(), get(), get(), get(), get(), get(), get()) }
    // Positional: both parameters are Strings, so lookup by type would mix them up.
    viewModel { params ->
        ExpenseEditorViewModel(params[0], params.values.getOrNull(1) as String?, get(), get(), get())
    }
    viewModel { params -> SettleUpViewModel(params[0], params[1], get(), get(), get(), get()) }
    viewModel { params -> ExpenseDetailViewModel(params[0], params[1], get(), get(), get()) }
    viewModel { params -> AddPeopleViewModel(params.getOrNull(), get(), get(), get()) }
    viewModel { params -> JoinGroupViewModel(params.getOrNull(), get()) }
    viewModelOf(::LoginViewModel)
    viewModelOf(::SignupViewModel)
}

fun appModules(): List<Module> = listOf(platformModule, networkModule, dataModule, viewModelModule)
