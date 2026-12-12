package com.roomsplits.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Returns a function that opens the platform's photo picker. [onImage] gets the chosen image as
 * JPEG/PNG/WebP bytes, already scaled down for upload on mobile, or null if nothing was picked.
 */
@Composable
expect fun rememberImagePicker(onImage: (ByteArray?) -> Unit): () -> Unit

/** Decodes encoded image bytes for display, or null if they can't be decoded. */
expect fun decodeImage(bytes: ByteArray): ImageBitmap?
