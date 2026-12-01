package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

const val DEV_TELEGRAM_HANDLE = "shakib_Ahmed_007"
const val DEFAULT_CUSTOM_PASSWORD = "Elite@2026"

data class SmsHistoryEntry(
    val id: String = "",
    val numberId: Long = 0L,
    val fullNumber: String = "",
    val range: String = "",
    val country: String = "",
    val serviceName: String = "Facebook",
    val status: String = "pending",
    val otp: String = "",
    val message: String = "",
    val virtualName: String = "",
    val passwordUsed: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

class LocalEliteStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _customPassword = MutableStateFlow(loadCustomPassword())
    val customPassword: StateFlow<String> = _customPassword.asStateFlow()

    private val _autoVirtualNameEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_VIRTUAL_NAME, true)
    )
    val autoVirtualNameEnabled: StateFlow<Boolean> = _autoVirtualNameEnabled.asStateFlow()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<SmsHistoryEntry>> = _history.asStateFlow()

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

    fun saveOrUpdateHistoryEntry(entry: SmsHistoryEntry) {
        val current = _history.value.toMutableList()
        val index = current.indexOfFirst {
            (entry.numberId > 0L && it.numberId == entry.numberId) ||
                (entry.fullNumber.isNotBlank() && it.fullNumber == entry.fullNumber && it.numberId == entry.numberId)
        }
        val mergedEntry = if (index >= 0) {
            val prev = current[index]
            entry.copy(
                id = entry.id.ifBlank { prev.id },
                otp = entry.otp.ifBlank { prev.otp },
                message = entry.message.ifBlank { prev.message },
                virtualName = entry.virtualName.ifBlank { prev.virtualName },
                passwordUsed = entry.passwordUsed.ifBlank { prev.passwordUsed },
                range = entry.range.ifBlank { prev.range },
                country = entry.country.ifBlank { prev.country },
                timestampMs = maxOf(entry.timestampMs, prev.timestampMs)
            )
        } else {
            entry.copy(id = entry.id.ifBlank { "num_${entry.numberId}_${entry.timestampMs}" })
        }

        if (index >= 0) {
            current.removeAt(index)
        }
        current.add(0, mergedEntry)
        val trimmed = current.take(MAX_HISTORY_ITEMS)
        persistHistory(trimmed)
        _history.value = trimmed
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY_JSON).apply()
        _history.value = emptyList()
    }

    private fun persistHistory(items: List<SmsHistoryEntry>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("numberId", item.numberId)
                    put("fullNumber", item.fullNumber)
                    put("range", item.range)
                    put("country", item.country)
                    put("serviceName", item.serviceName)
                    put("status", item.status)
                    put("otp", item.otp)
                    put("message", item.message)
                    put("virtualName", item.virtualName)
                    put("passwordUsed", item.passwordUsed)
                    put("timestampMs", item.timestampMs)
                }
            )
        }
        prefs.edit().putString(KEY_HISTORY_JSON, arr.toString()).apply()
    }

    private fun loadHistory(): List<SmsHistoryEntry> {
        val raw = prefs.getString(KEY_HISTORY_JSON, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<SmsHistoryEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    SmsHistoryEntry(
                        id = obj.optString("id", ""),
                        numberId = obj.optLong("numberId", 0L),
                        fullNumber = obj.optString("fullNumber", ""),
                        range = obj.optString("range", ""),
                        country = obj.optString("country", ""),
                        serviceName = obj.optString("serviceName", "Facebook"),
                        status = obj.optString("status", "pending"),
                        otp = obj.optString("otp", ""),
                        message = obj.optString("message", ""),
                        virtualName = obj.optString("virtualName", ""),
                        passwordUsed = obj.optString("passwordUsed", ""),
                        timestampMs = obj.optLong("timestampMs", 0L)
                    )
                )
            }
            list.sortedByDescending { it.timestampMs }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    companion object {
        private const val PREFS_NAME = "elite_local_store_v1"
        private const val KEY_CUSTOM_PASSWORD = "custom_password"
        private const val KEY_AUTO_VIRTUAL_NAME = "auto_virtual_name_enabled"
        private const val KEY_HISTORY_JSON = "sms_history_json"
        private const val MAX_HISTORY_ITEMS = 120
    }
}
