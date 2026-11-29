package com.roomsplits.app

import com.roomsplits.app.data.auth.InMemoryTokenStorage
import com.roomsplits.app.data.auth.SessionTokens
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.JvmSqlDriverFactory
import com.roomsplits.app.data.db.writeMeta
import com.roomsplits.app.data.remote.AppConfig
import com.roomsplits.app.data.remote.AuthApi
import com.roomsplits.app.data.remote.createHttpClient
import com.roomsplits.app.data.repository.AuthRepository
import com.roomsplits.app.data.repository.AuthState
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.model.User
import io.ktor.client.engine.mock.MockEngine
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
import kotlin.test.assertNull
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun storedSessionRestoresOfflineAndLogoutSignsOut() = runTest {
        val user = User("u1", "Asha", "asha@example.com", "INR", Instant.fromEpochSeconds(0))
        val storage = InMemoryTokenStorage().apply {
            write(AuthTokens("a", "r", Instant.fromEpochSeconds(4_000_000_000)))
        }
        val database = DatabaseProvider(JvmSqlDriverFactory(null)).apply {
            writeMeta("session.user", User.serializer(), user)
        }
        // The server is unreachable: launch must still sign in from local data.
        val http = createHttpClient(MockEngine { throw IOException("offline") }, AppConfig("https://api.test", false))
        val auth = AuthRepository(AuthApi(http), SessionTokens(storage), database)

        val app = AppViewModel(auth)
        assertEquals(AuthState.SignedIn(user), app.authState.first { it !is AuthState.Restoring })

        auth.logout()
        assertEquals(AuthState.SignedOut, app.authState.value)
        assertNull(storage.read())
    }
}
