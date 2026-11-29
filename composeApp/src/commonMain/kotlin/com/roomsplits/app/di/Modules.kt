package com.roomsplits.app.di

import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.remote.AuthApi
import com.roomsplits.app.data.remote.HealthApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.remote.platformHttpEngine
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.ui.screens.account.AccountViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Platform-specific bindings: PlatformInfo, AppConfig, SqlDriverFactory, TokenStorage. */
expect val platformModule: Module

val networkModule = module {
    single { createHttpClient(platformHttpEngine(), get()) }
    singleOf(::HealthApi)
    singleOf(::AuthApi)
}

val dataModule = module {
    singleOf(::DatabaseProvider)
    singleOf(::AuthRepository)
}

val viewModelModule = module {
    viewModelOf(::AccountViewModel)
}

fun appModules(): List<Module> = listOf(platformModule, networkModule, dataModule, viewModelModule)
