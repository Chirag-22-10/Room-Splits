package com.roomsplits.app.di

import org.koin.core.context.startKoin
import org.koin.dsl.KoinAppDeclaration
import org.koin.mp.KoinPlatformTools

/** Safe to call more than once: iOS may build its root view controller again. */
fun initKoin(config: KoinAppDeclaration = {}) {
    if (KoinPlatformTools.defaultContext().getOrNull() != null) return
    startKoin {
        config()
        modules(appModules())
    }
}
