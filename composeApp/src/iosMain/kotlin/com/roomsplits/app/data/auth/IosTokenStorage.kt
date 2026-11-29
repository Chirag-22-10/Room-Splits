package com.roomsplits.app.data.auth

import com.russhwolf.settings.ExperimentalSettingsImplementation
import com.russhwolf.settings.KeychainSettings
import platform.Foundation.NSUserDefaults

/**
 * Keychain-backed storage. Keychain items outlive the app, so a fresh install first clears anything
 * a previous install left behind; the marker lives in UserDefaults, which *is* wiped on uninstall.
 */
@OptIn(ExperimentalSettingsImplementation::class)
fun iosTokenStorage(): TokenStorage {
    val keychain = KeychainSettings(service = "com.roomsplits.auth")
    val defaults = NSUserDefaults.standardUserDefaults
    if (!defaults.boolForKey(INSTALLED_MARKER)) {
        keychain.clear()
        defaults.setBool(true, forKey = INSTALLED_MARKER)
    }
    return SettingsTokenStorage(keychain)
}

private const val INSTALLED_MARKER = "roomsplits.installed"
