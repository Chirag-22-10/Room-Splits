package com.roomsplits.app.ui.navigation

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.roomsplits.app.App
import com.roomsplits.app.data.auth.InMemoryTokenStorage
import com.roomsplits.app.data.auth.TokenStorage
import com.roomsplits.app.data.db.DatabaseProvider
import com.roomsplits.app.data.db.JvmSqlDriverFactory
import com.roomsplits.app.data.db.SqlDriverFactory
import com.roomsplits.app.data.db.writeMeta
import com.roomsplits.app.data.remote.AppConfig
import com.roomsplits.app.di.appModules
import com.roomsplits.shared.api.AuthTokens
import com.roomsplits.shared.model.User
import kotlinx.coroutines.runBlocking
import org.koin.compose.KoinApplication
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.time.Instant

/** Runs the real App with real Koin modules; only storage and the server address are swapped. */
@OptIn(ExperimentalTestApi::class)
class SessionNavigationTest {
    @AfterTest
    fun tearDown() = stopKoin()

    private val user = User("u1", "Asha Mehta", "asha@example.com", "INR", Instant.fromEpochSeconds(0))
    private val tokens = AuthTokens("access", "refresh", Instant.fromEpochSeconds(4_000_000_000))

    private fun testModule(storage: TokenStorage, database: SqlDriverFactory) = module {
        single<TokenStorage> { storage }
        single<SqlDriverFactory> { database }
        // Nothing listens here, so every request fails fast as "offline".
        single { AppConfig(apiBaseUrl = "http://127.0.0.1:9", debug = false) }
    }

    @Test
    fun signedOutUsersSeeLogin() = runComposeUiTest {
        val storage = InMemoryTokenStorage()
        setContent {
            KoinApplication(application = { modules(appModules() + testModule(storage, JvmSqlDriverFactory(null))) }) {
                App()
            }
        }
        waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("Welcome back").fetchSemanticsNodes().isNotEmpty() }
    }
}
