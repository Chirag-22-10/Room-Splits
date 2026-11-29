package com.roomsplits.app

import androidx.compose.ui.window.ComposeUIViewController
import com.roomsplits.app.di.initKoin

fun MainViewController() = ComposeUIViewController(configure = { initKoin() }) { App() }
