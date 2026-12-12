package com.roomsplits.app.platform

import androidx.compose.runtime.Composable

/** The JVM target only runs tests: no contacts. */
@Composable
actual fun rememberContactPicker(onPick: (List<PickedContact>) -> Unit): (() -> Unit)? = null
