package com.roomsplits.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

/** The JVM target only runs tests, so there's no picker. */
@Composable
actual fun rememberImagePicker(onImage: (ByteArray?) -> Unit): () -> Unit = { onImage(null) }

actual fun decodeImage(bytes: ByteArray): ImageBitmap? =
    runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
