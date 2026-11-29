package com.roomsplits.app.di

import com.roomsplits.app.ui.screens.account.AccountViewModel
import com.roomsplits.shared.AppInfo
import org.koin.dsl.koinApplication
import kotlin.test.Test
import kotlin.test.assertTrue

class ModulesTest {
    @Test
    fun appModulesResolveViewModels() {
        val koin = koinApplication { modules(appModules()) }.koin
        val viewModel = koin.get<AccountViewModel>()
        assertTrue(viewModel.state.value.versionLabel.contains(AppInfo.VERSION))
    }
}
