package com.roomsplits.app.ui.screens.account

import com.roomsplits.app.PlatformInfo
import com.roomsplits.app.data.auth.InMemoryTokenStorage
import com.roomsplits.app.data.auth.SessionTokens
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.remote.AppConfig
import com.roomsplits.app.data.remote.AuthApi
import com.roomsplits.app.data.remote.HealthApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.shared.result.AppError
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(serverUp: Boolean): AccountViewModel {
        val engine = MockEngine {
            if (serverUp) respond("OK", HttpStatusCode.OK) else throw IOException("down")
        }
        val http = createHttpClient(engine, AppConfig("https://api.test", debug = false))
        val auth = AuthRepository(
            AuthApi(http),
            SessionTokens(InMemoryTokenStorage()),
            DatabaseProvider { error("not used by these tests") },
        )
        return AccountViewModel(PlatformInfo("Test OS", "1.2.3"), HealthApi(http), auth)
    }

    // The HTTP call completes on Ktor's own dispatcher, so wait for the result rather than assuming it.
    private suspend fun AccountViewModel.settledStatus() =
        state.first { it.serverStatus != ServerStatus.Checking }.serverStatus

    @Test
    fun initialCheckUpdatesStatusQuietly() = runTest {
        val vm = viewModel(serverUp = true)
        assertEquals(ServerStatus.Online, vm.settledStatus())
        assertEquals("Version 1.2.3 · Test OS", vm.state.value.versionLabel)
    }

    @Test
    fun manualCheckAnnouncesTheResult() = runTest {
        val online = viewModel(serverUp = true)
        online.settledStatus()
        online.onIntent(AccountIntent.CheckServer)
        assertEquals(AccountEffect.ShowMessage("Server is online"), online.effects.first())

        val offline = viewModel(serverUp = false)
        assertEquals(ServerStatus.Offline, offline.settledStatus())
        offline.onIntent(AccountIntent.CheckServer)
        assertEquals(AccountEffect.ShowMessage(AppError.Network.message), offline.effects.first())
    }
}
