package com.roomsplits.app

import androidx.compose.ui.window.ComposeUIViewController
import com.roomsplits.app.di.initKoin
import com.roomsplits.app.platform.DeepLinks

// Swift calls this as MainViewControllerKt.MainViewController().
@Suppress("ktlint:standard:function-naming")
fun MainViewController() = ComposeUIViewController(configure = { initKoin() }) { App() }

/** Called from SwiftUI's onOpenURL for roomsplits:// links. */
fun handleDeepLink(url: String): Boolean = DeepLinks.handle(url)
