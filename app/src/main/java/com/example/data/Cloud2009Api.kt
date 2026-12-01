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

class Cloud2009Api {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val apiKey = "MK9N54KN7JE"

    private suspend fun executeGet(pathWithQuery: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$BASE_URL$pathWithQuery")
                .header("mauthapi", apiKey)
                .header("Accept", "application/json")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful || raw.isBlank()) {
                    return@withContext Result.failure(Exception("Cloud 2009 HTTP error (${response.code})"))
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
                .header("mauthapi", apiKey)
                .header("Accept", "application/json")
                .post(jsonBody.toString().toRequestBody(jsonMediaType))
                .build()

            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful || raw.isBlank()) {
                    return@withContext Result.failure(Exception("Cloud 2009 HTTP error (${response.code})"))
                }
                val json = JSONObject(raw)
                return@withContext Result.success(json)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchActiveRanges(): Result<List<SmsLyticRangeItem>> = withContext(Dispatchers.IO) {
        val res = executeGet("/liveaccess")
        res.onFailure { return@withContext Result.failure(it) }
        val root = res.getOrNull() ?: return@withContext Result.failure(Exception("Invalid response"))
        val dataObj = root.optJSONObject("data") ?: JSONObject()
        val servicesArr = dataObj.optJSONArray("services") ?: JSONArray()

        val list = mutableListOf<SmsLyticRangeItem>()
        for (i in 0 until servicesArr.length()) {
            val serviceObj = servicesArr.optJSONObject(i) ?: continue
            val service = serviceObj.optString("sid", "Facebook")
            val rangesArr = serviceObj.optJSONArray("ranges") ?: continue
            for (j in 0 until rangesArr.length()) {
                val range = rangesArr.optString(j).trim()
                if (range.isEmpty()) continue
                val prefix = range.replace("X", "", ignoreCase = true)
                val country = guessCountryFromPrefix(prefix)
                list.add(
                    SmsLyticRangeItem(
                        range = range,
                        service = service,
                        tag = "2009 V4",
                        hits = 100,
                        country = country,
                        flagEmoji = CountryFlagHelper.flagFor(country, prefix)
                    )
                )
            }
        }
        Result.success(list)
    }

    suspend fun requestNumber(range: String): Result<SmsLyticNumberData> = withContext(Dispatchers.IO) {
        val rid = range.replace("X", "", ignoreCase = true).trim()
        val body = JSONObject().apply {
            put("rid", rid)
        }
        val res = executePost("/getnum", body)
        res.onFailure { return@withContext Result.failure(it) }
        val root = res.getOrNull() ?: return@withContext Result.failure(Exception("Invalid response"))
        val data = root.optJSONObject("data") ?: JSONObject()

        val fullNum = data.optString("full_number", data.optString("no_plus_number", "")).removePrefix("+")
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
                status = "pending",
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
            val res = executeGet("/success-otp")
            res.onSuccess { root ->
                val data = root.optJSONObject("data") ?: JSONObject()
                val otps = data.optJSONArray("otps")
                if (otps != null) {
                    for (i in otps.length() - 1 downTo 0) {
                        val latest = otps.optJSONObject(i) ?: continue
                        val num = latest.optString("number", "").removePrefix("+")
                        if (num == numberWithoutPlus || numberWithoutPlus.endsWith(num) || num.endsWith(numberWithoutPlus)) {
                            val msg = latest.optString("message", "")
                            val code = extractOtpCode(msg)
                            return@withContext Result.success(
                                SmsLyticNumberData(
                                    id = System.currentTimeMillis(),
                                    number = "+$numberWithoutPlus",
                                    fullNumber = "+$numberWithoutPlus",
                                    noPlusNumber = numberWithoutPlus,
                                    country = "United Kingdom",
                                    operator = "Facebook",
                                    status = "success",
                                    otp = code,
                                    message = msg,
                                    range = ""
                                )
                            )
                        }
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
        private const val BASE_URL = "https://api.2oo9.cloud/MXS47FLFX0U/tnevs/@public/api"
    }
}
