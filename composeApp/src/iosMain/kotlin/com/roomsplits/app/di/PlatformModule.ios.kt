package com.roomsplits.app.di

import com.roomsplits.app.PlatformInfo
import com.roomsplits.app.data.auth.TokenStorage
import com.roomsplits.app.data.auth.iosTokenStorage
import com.roomsplits.app.data.db.IosSqlDriverFactory
import com.roomsplits.app.data.db.SqlDriverFactory
import com.roomsplits.app.data.remote.iosAppConfig
import com.roomsplits.shared.AppInfo
import com.roomsplits.shared.platformName
import org.koin.dsl.module

actual val platformModule = module {
    single { PlatformInfo(platform = platformName(), appVersion = AppInfo.VERSION) }
    single { iosAppConfig() }
    single<SqlDriverFactory> { IosSqlDriverFactory() }
    single<TokenStorage> { iosTokenStorage() }
}
