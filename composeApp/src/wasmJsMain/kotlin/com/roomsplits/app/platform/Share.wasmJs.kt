package com.roomsplits.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
actual fun rememberShareText(): (text: String) -> Boolean = remember { { text -> shareOrCopy(text) } }

/** Web Share API where available (mostly mobile browsers), otherwise the clipboard. */
private fun shareOrCopy(text: String): Boolean = js(
    """(function(t) {
        if (navigator.share) { navigator.share({ text: t }).catch(function() {}); return true; }
        if (navigator.clipboard) { navigator.clipboard.writeText(t); }
        return false;
    })(text)""",
)
