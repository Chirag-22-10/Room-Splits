package com.roomsplits.app.platform

import androidx.compose.runtime.Composable

/** The JVM target only runs tests: nothing to save to. */
@Composable
actual fun rememberFileExporter(onDone: (Boolean) -> Unit): (ExportFile) -> Unit = { onDone(false) }
