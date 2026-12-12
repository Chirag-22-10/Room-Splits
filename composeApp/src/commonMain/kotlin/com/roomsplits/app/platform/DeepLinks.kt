package com.roomsplits.app.platform

import com.roomsplits.shared.validation.InviteCodes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Links that open the app (`roomsplits://join/CODE`, `https://…/join/CODE`). Platforms hand URLs in here;
 * the signed-in navigation picks them up, so a link opened while logged out waits until after login.
 */
object DeepLinks {
    private val joinCode = MutableStateFlow<String?>(null)
    val pendingJoinCode: StateFlow<String?> = joinCode.asStateFlow()

    /** Returns true if [url] was a link this app understands. */
    fun handle(url: String): Boolean {
        if ("/join/" !in url) return false
        val code = InviteCodes.fromText(url) ?: return false
        joinCode.value = code
        return true
    }

    fun consumeJoinCode() {
        joinCode.value = null
    }
}
