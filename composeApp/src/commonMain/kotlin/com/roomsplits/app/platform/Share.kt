package com.roomsplits.app.platform

import androidx.compose.runtime.Composable

/**
 * Returns a function that shares [text] with the platform's share sheet. It returns true if a share
 * sheet was shown, or false if the text was copied to the clipboard instead (so the UI can say so).
 */
@Composable
expect fun rememberShareText(): (text: String) -> Boolean
