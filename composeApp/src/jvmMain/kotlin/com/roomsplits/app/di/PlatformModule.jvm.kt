package com.roomsplits.app.di

import com.roomsplits.app.PlatformInfo
import com.roomsplits.app.data.db.JvmSqlDriverFactory
import com.roomsplits.app.data.db.SqlDriverFactory
import com.roomsplits.shared.AppInfo
import com.roomsplits.shared.platformName
import com.roomsplits.app.data.remote.jvmAppConfig
import org.koin.dsl.module

actual val platformModule = module {
    single { PlatformInfo(platform = platformName(), appVersion = AppInfo.VERSION) }
    single { jvmAppConfig() }
    single<SqlDriverFactory> { JvmSqlDriverFactory.default() }
}
