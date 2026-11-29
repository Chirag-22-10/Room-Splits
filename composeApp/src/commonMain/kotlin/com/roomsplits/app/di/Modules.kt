package com.roomsplits.app.di

import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.ui.screens.account.AccountViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Platform-specific bindings: PlatformInfo, SqlDriverFactory, secure storage... */
expect val platformModule: Module

val dataModule = module {
    singleOf(::DatabaseProvider)
}

val viewModelModule = module {
    viewModelOf(::AccountViewModel)
}

fun appModules(): List<Module> = listOf(platformModule, dataModule, viewModelModule)
