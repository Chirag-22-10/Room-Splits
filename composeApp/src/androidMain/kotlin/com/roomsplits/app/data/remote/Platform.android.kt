package com.roomsplits.app.data.remote

import android.content.Context
import android.content.pm.ApplicationInfo
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp

actual fun platformHttpEngine(): HttpClientEngine = OkHttp.create()

/** 10.0.2.2 is the host machine as seen from the Android emulator. */
fun androidAppConfig(context: Context) = AppConfig(
    apiBaseUrl = "http://10.0.2.2:8080",
    debug = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
)
