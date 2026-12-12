package com.roomsplits.app.platform

import androidx.compose.runtime.Composable

/** Someone chosen in the phone's contact picker. Only what the person picked ever reaches the app. */
data class PickedContact(val id: String, val name: String, val email: String? = null, val phone: String? = null)

/**
 * The platform's own contact picker, which needs no contacts permission: Android's system picker,
 * iOS's CNContactPickerViewController, or the browser's Contact Picker API. Returns null where there is none
 * (e.g. desktop browsers), so the screen can hide the option. [onPick] gets an empty list when cancelled.
 */
@Composable
expect fun rememberContactPicker(onPick: (List<PickedContact>) -> Unit): (() -> Unit)?
