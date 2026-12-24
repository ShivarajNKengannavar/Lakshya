package com.lakshya.mobile

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** Connection settings. The device key is encrypted with a key kept in the Android Keystore. */
class Store(context: Context) {
    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "lakshya_secure",
        MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var baseUrl: String
        get() = prefs.getString("baseUrl", "") ?: ""
        set(value) { prefs.edit().putString("baseUrl", value).apply() }

    var deviceKey: String
        get() = prefs.getString("deviceKey", "") ?: ""
        set(value) { prefs.edit().putString("deviceKey", value).apply() }

    /** Highest alert id already shown on the phone, so each alert appears once. */
    var lastNotifiedId: Long
        get() = prefs.getLong("lastNotifiedId", 0L)
        set(value) { prefs.edit().putLong("lastNotifiedId", value).apply() }

    val configured: Boolean get() = baseUrl.isNotBlank() && deviceKey.isNotBlank()

    fun clear() { prefs.edit().clear().apply() }
}
