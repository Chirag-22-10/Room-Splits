package com.roomsplits.app.di

import com.roomsplits.app.PlatformInfo
import com.roomsplits.app.data.auth.KeystoreTokenStorage
import com.roomsplits.app.data.auth.TokenStorage
import com.roomsplits.app.data.db.AndroidSqlDriverFactory
import com.roomsplits.app.data.db.SqlDriverFactory
import com.roomsplits.app.data.remote.androidAppConfig
import com.roomsplits.shared.AppInfo
import com.roomsplits.shared.platformName
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

actual val platformModule = module {
    single { PlatformInfo(platform = platformName(), appVersion = AppInfo.VERSION) }
    single { androidAppConfig(androidContext()) }
    single<SqlDriverFactory> { AndroidSqlDriverFactory(androidContext()) }
    single<TokenStorage> { KeystoreTokenStorage(androidContext()) }
}
