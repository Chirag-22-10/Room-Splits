package com.roomsplits.shared.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReceiptsTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun detectsImagesByTheirContent() {
        assertEquals("image/jpeg", Receipts.detectType(bytes(0xFF, 0xD8, 0xFF, 0xE1, 0x00)))
        assertEquals("image/png", Receipts.detectType(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00)))
        val webp = "RIFF".encodeToByteArray() + bytes(0x10, 0, 0, 0) + "WEBPVP8 ".encodeToByteArray()
        assertEquals("image/webp", Receipts.detectType(webp))
    }

    @Test
    fun rejectsEverythingElse() {
        assertNull(Receipts.detectType(ByteArray(0)))
        assertNull(Receipts.detectType("%PDF-1.7".encodeToByteArray()))
        assertNull(Receipts.detectType("<svg xmlns=".encodeToByteArray()))
        assertNull(Receipts.detectType("RIFF\u0000\u0000\u0000\u0000WAVE".encodeToByteArray()), "RIFF but not WebP")
        assertNull(Receipts.detectType(bytes(0xFF, 0xD8)), "Too short")
    }
}
