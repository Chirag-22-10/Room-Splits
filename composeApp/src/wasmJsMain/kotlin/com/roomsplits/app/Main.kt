package com.roomsplits.app

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.roomsplits.app.di.initKoin
import com.roomsplits.app.platform.DeepLinks
import kotlinx.browser.document
import kotlinx.browser.window

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    initKoin()
    // Opening /join/CODE directly (a shared invite link) starts the join flow.
    DeepLinks.handle(window.location.href)
    ComposeViewport(document.body!!) { App() }
}
