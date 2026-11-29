package com.roomsplits.app.di

import com.roomsplits.app.ui.screens.account.AccountViewModel
import com.roomsplits.shared.AppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.koin.dsl.koinApplication
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ModulesTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun appModulesResolveViewModels() {
        val koin = koinApplication { modules(appModules()) }.koin
        val viewModel = koin.get<AccountViewModel>()
        assertTrue(viewModel.state.value.versionLabel.contains(AppInfo.VERSION))
    }
}
