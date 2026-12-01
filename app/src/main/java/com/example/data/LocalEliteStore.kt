package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

const val DEV_TELEGRAM_HANDLE = "shakib_Ahmed_007"
const val DEFAULT_CUSTOM_PASSWORD = "Elite@2026"

class LocalEliteStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _customPassword = MutableStateFlow(loadCustomPassword())
    val customPassword: StateFlow<String> = _customPassword.asStateFlow()

    private val _autoVirtualNameEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_VIRTUAL_NAME, true)
    )
    val autoVirtualNameEnabled: StateFlow<Boolean> = _autoVirtualNameEnabled.asStateFlow()

    private fun loadCustomPassword(): String {
        val saved = prefs.getString(KEY_CUSTOM_PASSWORD, null).orEmpty().trim()
        return saved.ifBlank { DEFAULT_CUSTOM_PASSWORD }
    }

    fun saveCustomPassword(password: String) {
        val cleaned = password.trim().ifBlank { DEFAULT_CUSTOM_PASSWORD }
        prefs.edit().putString(KEY_CUSTOM_PASSWORD, cleaned).apply()
        _customPassword.value = cleaned
    }

    fun setAutoVirtualNameEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_VIRTUAL_NAME, enabled).apply()
        _autoVirtualNameEnabled.value = enabled
    }

    companion object {
        private const val PREFS_NAME = "elite_local_store_v1"
        private const val KEY_CUSTOM_PASSWORD = "custom_password"
        private const val KEY_AUTO_VIRTUAL_NAME = "auto_virtual_name_enabled"
    }
}
