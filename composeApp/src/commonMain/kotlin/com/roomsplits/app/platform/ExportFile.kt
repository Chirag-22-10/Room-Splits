package com.roomsplits.app.platform

import androidx.compose.runtime.Composable

/** A file the app wants to hand to the person: save it, share it, open it in another app. */
class ExportFile(val name: String, val mimeType: String, val bytes: ByteArray)

/**
 * Returns a function that offers [ExportFile]s the platform's way: Android asks where to save,
 * iOS opens the share sheet (Save to Files, Mail, Numbers…), the Web downloads it.
 * [onDone] reports whether it went through (false if cancelled or unsupported).
 */
@Composable
expect fun rememberFileExporter(onDone: (Boolean) -> Unit = {}): (ExportFile) -> Unit
