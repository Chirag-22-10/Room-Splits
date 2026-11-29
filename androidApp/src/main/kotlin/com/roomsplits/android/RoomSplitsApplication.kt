package com.roomsplits.android

import android.app.Application
import com.roomsplits.app.di.initKoin
import org.koin.android.ext.koin.androidContext

class RoomSplitsApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        initKoin { androidContext(this@RoomSplitsApplication) }
    }
}
