package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class SmsLyticRangeItem(
    val range: String,
    val service: String,
    val tag: String,
    val hits: Int,
    val country: String,
    val flagEmoji: String
)

data class SmsLyticNumberData(
    val id: Long,
    val number: String,
    val fullNumber: String,
    val noPlusNumber: String,
    val country: String,
    val operator: String,
    val status: String,
    val otp: String,
    val message: String,
    val range: String
)

class SmsLyticApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val apiKey = "SmSLytic_6303d3510067ab47b5fabb103b99ff1d0f7db0dd"

    private suspend fun executeGet(pathWithQuery: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$BASE_URL$pathWithQuery")
                .header("mapikey", apiKey)
                .header("Accept", "application/json")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful || raw.isBlank()) {
                    return@withContext Result.failure(Exception("SMS Lytic HTTP error (${response.code})"))
                }
                val json = JSONObject(raw)
                return@withContext Result.success(json)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun executePost(path: String, jsonBody: JSONObject): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$BASE_URL$path")
                .header("mapikey", apiKey)
                .header("Accept", "application/json")
                .post(jsonBody.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful || raw.isBlank()) {
                    return@withContext Result.failure(Exception("SMS Lytic HTTP error (${response.code})"))
                }
                val json = JSONObject(raw)
                return@withContext Result.success(json)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchActiveRanges(): Result<List<SmsLyticRangeItem>> = withContext(Dispatchers.IO) {
        val res = executeGet("/active-ranges")
        res.onFailure { return@withContext Result.failure(it) }
        val root = res.getOrNull() ?: return@withContext Result.failure(Exception("Invalid response"))
        val dataObj = root.optJSONObject("data") ?: JSONObject()
        val arr = dataObj.optJSONArray("active_ranges") ?: JSONArray()

        val list = mutableListOf<SmsLyticRangeItem>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val range = item.optString("range", "").trim()
            if (range.isEmpty()) continue
            val service = item.optString("service", "General")
            val tag = item.optString("tag", "Standard")
            val hits = item.optInt("hits", 0)
            val prefix = range.replace("X", "", ignoreCase = true)
            val country = guessCountryFromPrefix(prefix)
            list.add(
                SmsLyticRangeItem(
                    range = range,
                    service = service,
                    tag = tag,
                    hits = hits,
                    country = country,
                    flagEmoji = CountryFlagHelper.flagFor(country, prefix)
                )
            )
        }
        Result.success(list.sortedByDescending { it.hits })
    }

    suspend fun requestNumber(range: String): Result<SmsLyticNumberData> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("range", range)
            put("is_national", false)
            put("remove_plus", false)
        }
        val res = executePost("/getnum", body)
        res.onFailure { return@withContext Result.failure(it) }
        val root = res.getOrNull() ?: return@withContext Result.failure(Exception("Invalid response"))
        val data = root.optJSONObject("data") ?: JSONObject()

        val fullNum = data.optString("full_number", data.optString("number", "")).removePrefix("+")
        val rawNum = data.optString("number", "+$fullNum")
        val country = data.optString("country", "United Kingdom")
        val operator = data.optString("operator", "Facebook")

        Result.success(
            SmsLyticNumberData(
                id = System.currentTimeMillis(),
                number = rawNum,
                fullNumber = if (rawNum.startsWith("+")) rawNum else "+$rawNum",
                noPlusNumber = fullNum,
                country = country,
                operator = operator,
                status = data.optString("status", "pending"),
                otp = "",
                message = "",
                range = range
            )
        )
    }

    suspend fun pollNumberOtp(numberWithoutPlus: String, waitSeconds: Int = 25): Result<SmsLyticNumberData> = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val timeoutMs = (waitSeconds * 1000L).coerceAtLeast(5000L)

        while (true) {
            val res = executeGet("/numsuccess/info?number=$numberWithoutPlus")
            res.onSuccess { root ->
                val data = root.optJSONObject("data") ?: JSONObject()
                val otps = data.optJSONArray("otps")
                if (otps != null && otps.length() > 0) {
                    val latest = otps.optJSONObject(otps.length() - 1)
                    if (latest != null) {
                        val msg = latest.optString("otp", latest.optString("message", ""))
                        val code = extractOtpCode(msg)
                        return@withContext Result.success(
                            SmsLyticNumberData(
                                id = System.currentTimeMillis(),
                                number = "+$numberWithoutPlus",
                                fullNumber = "+$numberWithoutPlus",
                                noPlusNumber = numberWithoutPlus,
                                country = latest.optString("country", "Unknown"),
                                operator = latest.optString("operator", "Facebook"),
                                status = "success",
                                otp = code,
                                message = msg,
                                range = ""
                            )
                        )
                    }
                }
            }

            if (System.currentTimeMillis() - startMs >= timeoutMs) {
                break
            }
            delay(3000L)
        }

        Result.success(
            SmsLyticNumberData(
                id = System.currentTimeMillis(),
                number = "+$numberWithoutPlus",
                fullNumber = "+$numberWithoutPlus",
                noPlusNumber = numberWithoutPlus,
                country = "Unknown",
                operator = "Facebook",
                status = "pending",
                otp = "",
                message = "",
                range = ""
            )
        )
    }

    private fun extractOtpCode(text: String): String {
        if (text.isBlank()) return ""
        val match = Regex("""\b(\d{4,8})\b""").find(text)
        return match?.groupValues?.getOrNull(1).orEmpty().ifBlank { text.take(10) }
    }

    private fun guessCountryFromPrefix(prefix: String): String {
        return when {
            prefix.startsWith("44") -> "United Kingdom"
            prefix.startsWith("1") -> "United States"
            prefix.startsWith("33") -> "France"
            prefix.startsWith("49") -> "Germany"
            prefix.startsWith("91") -> "India"
            prefix.startsWith("880") -> "Bangladesh"
            prefix.startsWith("62") -> "Indonesia"
            prefix.startsWith("55") -> "Brazil"
            else -> "Global / International"
        }
    }

    companion object {
        private const val BASE_URL = "https://smslytic.xyz/v1"
    }
}
