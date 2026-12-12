package com.roomsplits.app.platform

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext

/**
 * Android's system picker for a contact's email address. Picking grants the app access to just that one
 * entry, so no READ_CONTACTS permission is needed. Room Splits links people by email, so that's what's picked.
 */
@Composable
actual fun rememberContactPicker(onPick: (List<PickedContact>) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val current by rememberUpdatedState(onPick)
    val launcher = rememberLauncherForActivityResult(PickEmail) { uri ->
        current(uri?.let { read(context, it) }?.let(::listOf).orEmpty())
    }
    return { launcher.launch(Unit) }
}

private object PickEmail : ActivityResultContract<Unit, Uri?>() {
    override fun createIntent(context: Context, input: Unit) =
        Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Email.CONTENT_TYPE)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        intent?.data.takeIf { resultCode == Activity.RESULT_OK }
}

private fun read(context: Context, uri: Uri): PickedContact? = runCatching {
    val columns = arrayOf(
        ContactsContract.CommonDataKinds.Email.CONTACT_ID,
        ContactsContract.CommonDataKinds.Email.DISPLAY_NAME_PRIMARY,
        ContactsContract.CommonDataKinds.Email.ADDRESS,
    )
    context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
        if (!cursor.moveToFirst()) return@use null
        val email = cursor.getString(2)
        PickedContact(
            id = cursor.getString(0) ?: email,
            name = cursor.getString(1) ?: email.substringBefore('@'),
            email = email,
        )
    }
}.getOrNull()
