package com.roomsplits.shared.model

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** A photo of the receipt attached to an expense. The image itself is fetched separately. */
@Serializable
data class ReceiptInfo(val contentType: String, val uploadedAt: Instant)

object Receipts {
    /** Uploads above this are refused; apps shrink photos well below it first. */
    const val MAX_BYTES = 5 * 1024 * 1024

    /** Longest side apps scale photos down to before uploading. */
    const val MAX_DIMENSION = 1600

    /**
     * The image type from the file's first bytes, or null if it isn't a JPEG, PNG or WebP.
     * Checking the content (not the file name or header) keeps anything else off the server.
     */
    fun detectType(bytes: ByteArray): String? = when {
        bytes.startsWith(0xFF, 0xD8, 0xFF) -> "image/jpeg"

        bytes.startsWith(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> "image/png"

        bytes.size >= 12 && bytes.startsWith(0x52, 0x49, 0x46, 0x46) &&
            bytes.copyOfRange(8, 12).contentEquals(byteArrayOf(0x57, 0x45, 0x42, 0x50)) -> "image/webp"

        else -> null
    }

    private fun ByteArray.startsWith(vararg prefix: Int): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it].toByte() }
}
