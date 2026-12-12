package com.roomsplits.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.roomsplits.shared.model.Receipts
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.Image
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSData
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIViewController
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.memcpy
import kotlin.math.max

@Composable
actual fun rememberImagePicker(onImage: (ByteArray?) -> Unit): () -> Unit {
    val current by rememberUpdatedState(onImage)
    // Kept for the composable's lifetime: the picker only holds its delegate weakly.
    val delegate = remember { PickerDelegate { current(it) } }
    return remember {
        {
            val configuration = PHPickerConfiguration().apply {
                filter = PHPickerFilter.imagesFilter
                selectionLimit = 1
            }
            val picker = PHPickerViewController(configuration).apply { this.delegate = delegate }
            topViewController()?.presentViewController(picker, animated = true, completion = null)
        }
    }
}

private class PickerDelegate(private val onImage: (ByteArray?) -> Unit) :
    NSObject(),
    PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        val result = didFinishPicking.firstOrNull() as? PHPickerResult ?: return onImage(null)
        // HEIC, PNG or JPEG: UIImage reads them all and we re-encode as JPEG.
        result.itemProvider.loadDataRepresentationForTypeIdentifier("public.image") { data, _ ->
            val bytes = data?.let(::UIImage)?.let(::shrink)
            dispatch_async(dispatch_get_main_queue()) { onImage(bytes) }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun shrink(image: UIImage): ByteArray? {
    val (width, height) = image.size.useContents { width to height }
    val scale = minOf(1.0, Receipts.MAX_DIMENSION / max(width, height))
    val targetWidth = width * scale
    val targetHeight = height * scale
    val renderer = UIGraphicsImageRenderer(size = CGSizeMake(targetWidth, targetHeight))
    val scaled = renderer.imageWithActions { image.drawInRect(CGRectMake(0.0, 0.0, targetWidth, targetHeight)) }
    return UIImageJPEGRepresentation(scaled, 0.82)?.toByteArray()
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
    return bytes
}

private fun topViewController(): UIViewController? {
    var controller = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (controller?.presentedViewController != null) controller = controller.presentedViewController
    return controller
}

actual fun decodeImage(bytes: ByteArray): ImageBitmap? =
    runCatching { Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
