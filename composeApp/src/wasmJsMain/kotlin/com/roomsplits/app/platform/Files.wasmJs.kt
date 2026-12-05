package com.roomsplits.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.browser.document
import org.khronos.webgl.Int8Array
import org.khronos.webgl.set
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.url.URL
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag

@Composable
actual fun rememberFileExporter(onDone: (Boolean) -> Unit): (ExportFile) -> Unit {
    val done by rememberUpdatedState(onDone)
    return remember {
        { file ->
            val array = Int8Array(file.bytes.size)
            file.bytes.forEachIndexed { i, byte -> array[i] = byte }
            val blob = Blob(arrayOf<JsAny?>(array).toJsArray(), BlobPropertyBag(type = file.mimeType))
            val url = URL.createObjectURL(blob)
            val link = document.createElement("a") as HTMLAnchorElement
            link.href = url
            link.download = file.name
            link.click()
            URL.revokeObjectURL(url)
            done(true)
        }
    }
}
