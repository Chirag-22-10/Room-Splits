package com.roomsplits.app.di

import com.roomsplits.app.ui.screens.account.AccountViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** Platform-specific bindings (Android Context, Keychain, browser storage...). */
expect val platformModule: Module

val viewModelModule = module {
    viewModelOf(::AccountViewModel)
}

fun appModules(): List<Module> = listOf(platformModule, viewModelModule)
