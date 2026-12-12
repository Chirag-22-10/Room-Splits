package com.roomsplits.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** The browser's Contact Picker API (Chrome on Android); null where browsers don't offer it. */
@Composable
actual fun rememberContactPicker(onPick: (List<PickedContact>) -> Unit): (() -> Unit)? {
    val current by rememberUpdatedState(onPick)
    val supported = remember { contactPickerSupported() }
    if (!supported) return null
    return remember { { selectContacts { json -> current(json?.toString()?.let(::parse).orEmpty()) } } }
}

private fun contactPickerSupported(): Boolean = js("('contacts' in navigator) && ('ContactsManager' in window)")

private fun selectContacts(callback: (JsString?) -> Unit): Unit = js(
    """navigator.contacts.select(['name', 'email', 'tel'], { multiple: true })
        .then(function (list) { callback(JSON.stringify(list)); })
        .catch(function () { callback(null); })""",
)

private fun parse(json: String): List<PickedContact> = runCatching {
    (Json.parseToJsonElement(json) as JsonArray).mapIndexedNotNull { index, element ->
        val obj = element as? JsonObject ?: return@mapIndexedNotNull null
        fun first(key: String) = obj[key]?.jsonArray?.firstOrNull()?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        val email = first("email")
        val name = first("name") ?: email?.substringBefore('@') ?: return@mapIndexedNotNull null
        PickedContact("web-$index-$name", name, email, first("tel"))
    }
}.getOrDefault(emptyList())
