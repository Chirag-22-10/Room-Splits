package com.roomsplits.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.browser.document
import org.jetbrains.skia.Image
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import org.khronos.webgl.get
import org.w3c.dom.HTMLInputElement
import org.w3c.files.FileReader
import org.w3c.files.get

@Composable
actual fun rememberImagePicker(onImage: (ByteArray?) -> Unit): () -> Unit {
    val current by rememberUpdatedState(onImage)
    return remember { { pickFile { current(it) } } }
}

/** A hidden file input; browsers already convert iPhone photos to JPEG when picking. */
private fun pickFile(onResult: (ByteArray?) -> Unit) {
    val input = document.createElement("input") as HTMLInputElement
    input.type = "file"
    input.accept = "image/jpeg,image/png,image/webp"
    input.onchange = {
        val file = input.files?.get(0)
        if (file == null) {
            onResult(null)
        } else {
            val reader = FileReader()
            reader.onload = {
                val buffer = reader.result as? ArrayBuffer
                onResult(buffer?.let { Int8Array(it) }?.let { array -> ByteArray(array.length) { array[it] } })
            }
            reader.onerror = { onResult(null) }
            reader.readAsArrayBuffer(file)
        }
    }
    input.click()
}

actual fun decodeImage(bytes: ByteArray): ImageBitmap? =
    runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
