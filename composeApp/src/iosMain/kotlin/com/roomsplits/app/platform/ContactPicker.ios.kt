package com.roomsplits.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import platform.Contacts.CNContact
import platform.Contacts.CNLabeledValue
import platform.Contacts.CNPhoneNumber
import platform.ContactsUI.CNContactPickerDelegateProtocol
import platform.ContactsUI.CNContactPickerViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.darwin.NSObject

/** iOS's contact picker: runs outside the app, so no contacts permission; several people can be picked at once. */
@Composable
actual fun rememberContactPicker(onPick: (List<PickedContact>) -> Unit): (() -> Unit)? {
    val current by rememberUpdatedState(onPick)
    // Kept for the composable's lifetime: the picker only holds its delegate weakly.
    val delegate = remember { ContactDelegate { current(it) } }
    return remember {
        {
            val picker = CNContactPickerViewController().apply { this.delegate = delegate }
            topViewController()?.presentViewController(picker, animated = true, completion = null)
        }
    }
}

private class ContactDelegate(private val onPick: (List<PickedContact>) -> Unit) :
    NSObject(),
    CNContactPickerDelegateProtocol {
    override fun contactPicker(picker: CNContactPickerViewController, didSelectContacts: List<*>) {
        onPick(didSelectContacts.filterIsInstance<CNContact>().mapNotNull(::toPicked))
    }

    override fun contactPickerDidCancel(picker: CNContactPickerViewController) = onPick(emptyList())
}

private fun toPicked(contact: CNContact): PickedContact? {
    val name = listOf(contact.givenName, contact.familyName).filter { it.isNotBlank() }.joinToString(" ")
        .ifBlank { contact.organizationName }
    val email = contact.emailAddresses.filterIsInstance<CNLabeledValue>().firstNotNullOfOrNull { it.value as? String }
    val phone = contact.phoneNumbers.filterIsInstance<CNLabeledValue>()
        .firstNotNullOfOrNull { (it.value as? CNPhoneNumber)?.stringValue }
    if (name.isBlank() && email == null) return null
    return PickedContact(contact.identifier, name.ifBlank { email!!.substringBefore('@') }, email, phone)
}

private fun topViewController(): UIViewController? {
    var controller = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (controller?.presentedViewController != null) controller = controller.presentedViewController
    return controller
}
