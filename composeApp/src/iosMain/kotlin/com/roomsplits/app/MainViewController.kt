package com.roomsplits.app

import androidx.compose.ui.window.ComposeUIViewController
import com.roomsplits.app.di.initKoin

// Swift calls this as MainViewControllerKt.MainViewController().
@Suppress("ktlint:standard:function-naming")
fun MainViewController() = ComposeUIViewController(configure = { initKoin() }) { App() }
