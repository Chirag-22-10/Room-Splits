package com.roomsplits.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberShareText(): (text: String) -> Boolean = remember {
    { text ->
        var top: UIViewController? = UIApplication.sharedApplication.keyWindow?.rootViewController
        while (top?.presentedViewController != null) top = top.presentedViewController
        val presenter = top
        if (presenter == null) {
            false
        } else {
            val sheet = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
            // iPad shows the sheet as a popover, which needs an anchor.
            sheet.popoverPresentationController?.let { popover ->
                popover.sourceView = presenter.view
                popover.sourceRect = CGRectMake(0.0, 0.0, 1.0, 1.0)
            }
            presenter.presentViewController(sheet, animated = true, completion = null)
            true
        }
    }
}
