package com.roomsplits.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Composable
actual fun rememberFileExporter(onDone: (Boolean) -> Unit): (ExportFile) -> Unit {
    val done by rememberUpdatedState(onDone)
    return remember {
        { file ->
            // The share sheet needs a real file: write it to the app's temporary folder first.
            val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + file.name)
            val data = file.bytes.usePinned {
                NSData.create(bytes = it.addressOf(0), length = file.bytes.size.toULong())
            }
            if (!data.writeToURL(url, atomically = true)) {
                done(false)
            } else {
                val sheet = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
                sheet.setCompletionWithItemsHandler { _, completed, _, _ -> done(completed) }
                val top = topController()
                // iPad shows the sheet as a popover, which needs an anchor.
                sheet.popoverPresentationController?.sourceView = top?.view
                top?.presentViewController(sheet, animated = true, completion = null) ?: done(false)
            }
        }
    }
}

private fun topController(): UIViewController? {
    var controller = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (controller?.presentedViewController != null) controller = controller.presentedViewController
    return controller
}
