package com.roomsplits.shared.validation

/** Invite codes: 8 characters from an alphabet without look-alikes (0/O, 1/I/L), shown as XXXX-XXXX. */
object InviteCodes {
    const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    const val LENGTH = 8

    /** Accepts any casing, spaces and dashes; returns the canonical code or null if it can't be one. */
    fun normalize(input: String): String? {
        val raw = input.uppercase().filter { it.isLetterOrDigit() }
        return raw.takeIf { it.length == LENGTH && it.all { c -> c in ALPHABET } }
    }

    fun format(code: String): String = code.chunked(LENGTH / 2).joinToString("-")

    /** Pulls a code out of a shared link (`.../join/CODE`, `roomsplits://join/CODE`) or plain text. */
    fun fromText(text: String): String? {
        val afterJoin = text.substringAfterLast("/join/", missingDelimiterValue = text)
        return normalize(afterJoin.substringBefore('?').substringBefore('#'))
    }
}
