package com.roomsplits.app.di

import com.roomsplits.app.PlatformInfo
import com.roomsplits.app.data.auth.SettingsTokenStorage
import com.roomsplits.app.data.auth.TokenStorage
import com.roomsplits.app.data.db.JvmSqlDriverFactory
import com.roomsplits.app.data.db.SqlDriverFactory
import com.roomsplits.app.data.remote.jvmAppConfig
import com.roomsplits.shared.AppInfo
import com.roomsplits.shared.platformName
import com.russhwolf.settings.PreferencesSettings
import org.koin.dsl.module
import java.util.prefs.Preferences

actual val platformModule = module {
    single { PlatformInfo(platform = platformName(), appVersion = AppInfo.VERSION) }
    single { jvmAppConfig() }
    single<SqlDriverFactory> { JvmSqlDriverFactory.default() }
    single<TokenStorage> { SettingsTokenStorage(PreferencesSettings(Preferences.userRoot().node("com/roomsplits"))) }
}
