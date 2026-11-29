package com.roomsplits.app.di

import com.roomsplits.app.PlatformInfo
import com.roomsplits.app.data.auth.SettingsTokenStorage
import com.roomsplits.app.data.auth.TokenStorage
import com.roomsplits.app.data.db.SqlDriverFactory
import com.roomsplits.app.data.db.WebSqlDriverFactory
import com.roomsplits.app.data.remote.webAppConfig
import com.roomsplits.shared.AppInfo
import com.roomsplits.shared.platformName
import com.russhwolf.settings.StorageSettings
import org.koin.dsl.module

actual val platformModule = module {
    single { PlatformInfo(platform = platformName(), appVersion = AppInfo.VERSION) }
    single { webAppConfig() }
    single<SqlDriverFactory> { WebSqlDriverFactory() }

    // localStorage is readable by any script on the page; the app ships no third-party scripts, and the
    // access token is short-lived. A cookie-based session would be the next hardening step for Web.
    single<TokenStorage> { SettingsTokenStorage(StorageSettings()) }
}
