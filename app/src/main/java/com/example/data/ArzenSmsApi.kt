package com.example.data

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class FacebookRangeItem(
    val range: String,
    val prefix: String,
    val country: String,
    val dial: String,
    val count: Int,
    val lastAt: Long,
    val bulk: Boolean,
    val isHot: Boolean,
    val flagEmoji: String
)

data class LiveConsoleHit(
    val id: Long,
    val ts: Long,
    val range: String,
    val service: String,
    val message: String,
    val country: String,
    val lang: String,
    val server: String,
    val bulk: Boolean,
    val flagEmoji: String
)

data class LiveConsoleSnapshot(
    val hits: List<LiveConsoleHit>,
    val total: Int,
    val perMin: List<Int>,
    val topRanges: List<Pair<String, Int>>,
    val topCountries: List<Pair<String, Int>>,
    val maxHitId: Long
)

data class ArzenNumberData(
    val id: Long,
    val number: String,
    val fullNumber: String,
    val nationalNumber: String,
    val noPlusNumber: String,
    val dial: String,
    val country: String,
    val operator: String,
    val service: String,
    val status: String,
    val otp: String,
    val message: String,
    val range: String,
    val createdAt: Long,
    val expiresAt: Long
)

class ArzenApiException(
    val code: String,
    override val message: String,
    val retryAfterSec: Int = 0
) : Exception(message)

class ArzenSmsApi {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun getApiKeyOrNull(): String? {
        val raw = try {
            BuildConfig.ARZEN_SMS_API_KEY
        } catch (_: Throwable) {
            ""
        }.trim()
        if (raw.isBlank() || raw == "YOUR_ARZEN_SMS_API_KEY" || raw == "null") {
            return null
        }
        return raw
    }

    fun isApiKeyConfigured(): Boolean = getApiKeyOrNull() != null

    private suspend fun executeCall(
        method: String,
        pathWithQuery: String,
        jsonBody: JSONObject? = null,
        maxRetries: Int = 2
    ): Result<Any> = withContext(Dispatchers.IO) {
        val apiKey = getApiKeyOrNull()
            ?: return@withContext Result.failure(
                ArzenApiException(
                    code = "missing_api_key",
                    message = "ARZEN_SMS_API_KEY is not configured. Add it in AI Studio Secrets panel."
                )
            )

        var lastError: Exception? = null
        for (attempt in 0..maxRetries) {
            try {
                val requestBuilder = Request.Builder()
                    .url("$BASE_URL$pathWithQuery")
                    .header("X-API-Key", apiKey)
                    .header("Accept", "application/json")

                if (method == "POST") {
                    val bodyStr = jsonBody?.toString() ?: "{}"
                    requestBuilder.post(bodyStr.toRequestBody(jsonMediaType))
                } else {
                    requestBuilder.get()
                }

                client.newCall(requestBuilder.build()).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (raw.isBlank()) {
                        if (response.code in listOf(429, 502, 503) && attempt < maxRetries) {
                            delay((1L shl attempt) * 1000L)
                            return@use
                        }
                        return@withContext Result.failure(
                            ArzenApiException("http_${response.code}", "Empty server response (${response.code})")
                        )
                    }

                    val json = try {
                        JSONObject(raw)
                    } catch (_: Throwable) {
                        if (response.code in listOf(429, 502, 503, 504) && attempt < maxRetries) {
                            delay((1L shl attempt) * 1000L)
                            return@use
                        }
                        return@withContext Result.failure(
                            ArzenApiException(
                                code = "http_${response.code}",
                                message = "Unexpected server response (${response.code})"
                            )
                        )
                    }
                    if (json.optBoolean("ok", false)) {
                        val data = json.opt("data") ?: JSONObject()
                        return@withContext Result.success(data)
                    }

                    val errObj = json.optJSONObject("error")
                    val code = errObj?.optString("code").orEmpty().ifBlank { "api_error" }
                    val msg = errObj?.optString("message").orEmpty().ifBlank { "Request failed" }
                    val retryAfter = errObj?.optInt("retry_after", 0) ?: 0

                    if (response.code in listOf(429, 502, 503) && attempt < maxRetries) {
                        val waitSec = if (retryAfter > 0) retryAfter else (1 shl attempt)
                        delay(waitSec.coerceAtMost(10) * 1000L)
                        return@use
                    }

                    return@withContext Result.failure(ArzenApiException(code, msg, retryAfter))
                }
            } catch (e: Exception) {
                lastError = e
                if (attempt < maxRetries) {
                    delay((1L shl attempt) * 900L)
                }
            }
        }
        Result.failure(
            lastError ?: ArzenApiException("network_error", "Network request to ArzenSms failed")
        )
    }

    suspend fun fetchFacebookRanges(): Result<List<FacebookRangeItem>> = coroutineScope {
        val rangesDeferred = async {
            executeCall("GET", "/ranges?service=Facebook&per_page=150&minutes=1440")
        }
        val hotDeferred = async {
            executeCall("GET", "/hot")
        }
        val consoleDeferred = async {
            executeCall("GET", "/console?service=Facebook&limit=120")
        }

        val rangesRes = rangesDeferred.await()
        if (rangesRes.isFailure) {
            return@coroutineScope Result.failure(
                rangesRes.exceptionOrNull() ?: Exception("Failed to load Facebook ranges")
            )
        }

        val hotRes = hotDeferred.await()
        val consoleRes = consoleDeferred.await()

        val hotFacebookRanges = linkedSetOf<String>()
        var hotLastAt = 0L
        val hotArray = hotRes.getOrNull() as? JSONArray
        if (hotArray != null) {
            for (i in 0 until hotArray.length()) {
                val obj = hotArray.optJSONObject(i) ?: continue
                val svc = obj.optString("service", "")
                if (isFacebookService(svc)) {
                    hotLastAt = maxOf(hotLastAt, obj.optLong("last_at", 0L))
                    val arr = obj.optJSONArray("ranges") ?: continue
                    for (j in 0 until arr.length()) {
                        val r = arr.optString(j).trim()
                        if (r.isNotEmpty()) hotFacebookRanges.add(r)
                    }
                }
            }
        }

        val consoleRangeCounts = mutableMapOf<String, Int>()
        val consoleRangeCountry = mutableMapOf<String, String>()
        val consoleRangeLastAt = mutableMapOf<String, Long>()
        val consoleObj = consoleRes.getOrNull() as? JSONObject
        if (consoleObj != null) {
            val hits = consoleObj.optJSONArray("hits")
            if (hits != null) {
                for (i in 0 until hits.length()) {
                    val h = hits.optJSONObject(i) ?: continue
                    val svc = h.optString("service", h.optString("sid", ""))
                    if (!isFacebookService(svc)) continue
                    val r = h.optString("range", "").trim()
                    if (r.isEmpty()) continue
                    consoleRangeCounts[r] = (consoleRangeCounts[r] ?: 0) + 1
                    val country = h.optString("country", "").trim()
                    if (country.isNotEmpty()) consoleRangeCountry.putIfAbsent(r, country)
                    val ts = h.optLong("ts", 0L)
                    consoleRangeLastAt[r] = maxOf(consoleRangeLastAt[r] ?: 0L, ts)
                }
            }
        }

        val merged = linkedMapOf<String, FacebookRangeItem>()
        val rangesObj = rangesRes.getOrNull() as? JSONObject
        val items = rangesObj?.optJSONArray("items")
        if (items != null) {
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val svc = item.optString("service", "")
                if (svc.isNotBlank() && !isFacebookService(svc)) continue
                val range = item.optString("range", "").trim()
                if (range.isEmpty()) continue
                val prefix = item.optString("prefix", range.replace("X", "", ignoreCase = true))
                val country = item.optString("country", consoleRangeCountry[range] ?: "Unknown")
                val dial = item.optString("dial", "")
                val count = maxOf(item.optInt("count", 0), consoleRangeCounts[range] ?: 0)
                val lastAt = maxOf(item.optLong("last_at", 0L), consoleRangeLastAt[range] ?: 0L)
                val bulk = item.optBoolean("bulk", false)
                val isHot = hotFacebookRanges.contains(range) || (consoleRangeCounts[range] ?: 0) >= 2 || count >= 4
                merged[range] = FacebookRangeItem(
                    range = range,
                    prefix = prefix,
                    country = country,
                    dial = dial,
                    count = count,
                    lastAt = lastAt,
                    bulk = bulk,
                    isHot = isHot,
                    flagEmoji = CountryFlagHelper.flagFor(country, dial.ifBlank { prefix })
                )
            }
        }

        // Also include any hot Facebook ranges not yet listed in /ranges
        hotFacebookRanges.forEach { hotRange ->
            if (!merged.containsKey(hotRange)) {
                val prefix = hotRange.replace("X", "", ignoreCase = true)
                val country = consoleRangeCountry[hotRange] ?: "Hot Route"
                merged[hotRange] = FacebookRangeItem(
                    range = hotRange,
                    prefix = prefix,
                    country = country,
                    dial = "",
                    count = maxOf(consoleRangeCounts[hotRange] ?: 1, 1),
                    lastAt = maxOf(consoleRangeLastAt[hotRange] ?: hotLastAt, 0L),
                    bulk = false,
                    isHot = true,
                    flagEmoji = CountryFlagHelper.flagFor(country, prefix)
                )
            }
        }

        // Sort: Hot & High-OTP-traffic ranges first, then by count & recency
        val sorted = merged.values.sortedWith(
            compareByDescending<FacebookRangeItem> { it.isHot }
                .thenByDescending { it.count }
                .thenByDescending { it.lastAt }
        )
        Result.success(sorted)
    }

    suspend fun fetchFacebookConsole(afterId: Long = 0L): Result<LiveConsoleSnapshot> {
        val res = executeCall("GET", "/console?service=Facebook&limit=100&after_id=$afterId")
        val obj = res.getOrNull() as? JSONObject
            ?: return Result.failure(res.exceptionOrNull() ?: Exception("Invalid console response"))

        val hitsList = mutableListOf<LiveConsoleHit>()
        var maxHitId = afterId
        val hitsArr = obj.optJSONArray("hits")
        if (hitsArr != null) {
            for (i in 0 until hitsArr.length()) {
                val h = hitsArr.optJSONObject(i) ?: continue
                val svc = h.optString("service", h.optString("sid", ""))
                if (svc.isNotBlank() && !isFacebookService(svc)) continue
                val id = h.optLong("id", 0L)
                maxHitId = maxOf(maxHitId, id)
                val country = h.optString("country", "Unknown")
                val range = h.optString("range", "")
                hitsList.add(
                    LiveConsoleHit(
                        id = id,
                        ts = h.optLong("ts", 0L),
                        range = range,
                        service = svc.ifBlank { "Facebook" },
                        message = h.optString("message", ""),
                        country = country,
                        lang = h.optString("lang", ""),
                        server = h.optString("server", ""),
                        bulk = h.optBoolean("bulk", false),
                        flagEmoji = CountryFlagHelper.flagFor(country, range)
                    )
                )
            }
        }

        val perMin = mutableListOf<Int>()
        val perMinArr = obj.optJSONArray("per_min")
        if (perMinArr != null) {
            for (i in 0 until perMinArr.length()) {
                perMin.add(perMinArr.optInt(i, 0))
            }
        }

        val topRanges = parseNameCountArray(obj.optJSONArray("ranges"))
        val topCountries = parseNameCountArray(obj.optJSONArray("countries"))

        return Result.success(
            LiveConsoleSnapshot(
                hits = hitsList.sortedByDescending { it.ts },
                total = obj.optInt("total", hitsList.size),
                perMin = perMin,
                topRanges = topRanges,
                topCountries = topCountries,
                maxHitId = maxHitId
            )
        )
    }

    suspend fun requestFacebookNumber(range: String): Result<ArzenNumberData> {
        val body = JSONObject().apply {
            put("range", range)
            put("service", "Facebook")
        }
        val res = executeCall("POST", "/numbers", body)
        val obj = res.getOrNull() as? JSONObject
            ?: return Result.failure(res.exceptionOrNull() ?: Exception("Unable to allocate number"))
        return Result.success(parseNumber(obj))
    }

    suspend fun pollNumberOtp(numberId: Long, waitSeconds: Int = 25): Result<ArzenNumberData> {
        val res = executeCall("GET", "/numbers/$numberId?wait=$waitSeconds")
        val obj = res.getOrNull() as? JSONObject
            ?: return Result.failure(res.exceptionOrNull() ?: Exception("Failed to check OTP"))
        return Result.success(parseNumber(obj))
    }

    suspend fun cancelNumber(numberId: Long): Result<ArzenNumberData> {
        val res = executeCall("POST", "/numbers/$numberId/cancel", JSONObject())
        val obj = res.getOrNull() as? JSONObject
            ?: return Result.failure(res.exceptionOrNull() ?: Exception("Failed to cancel number"))
        return Result.success(parseNumber(obj))
    }

    suspend fun fetchNumberHistory(perPage: Int = 50): Result<List<ArzenNumberData>> {
        val res = executeCall("GET", "/numbers?per_page=$perPage")
        val obj = res.getOrNull() as? JSONObject
            ?: return Result.failure(res.exceptionOrNull() ?: Exception("Failed to fetch history"))
        val items = obj.optJSONArray("items") ?: return Result.success(emptyList())
        val list = mutableListOf<ArzenNumberData>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val parsed = parseNumber(item)
            if (parsed.service.isBlank() || isFacebookService(parsed.service)) {
                list.add(parsed)
            }
        }
        return Result.success(list)
    }

    private fun parseNumber(obj: JSONObject): ArzenNumberData {
        val rawNumber = obj.optString("number", "")
        val fullNumber = obj.optString("full_number", "").ifBlank {
            if (rawNumber.startsWith("+")) rawNumber else "+$rawNumber"
        }
        val noPlus = obj.optString("no_plus_number", "").ifBlank {
            fullNumber.removePrefix("+")
        }
        val national = obj.optString("national_number", "").ifBlank { noPlus }
        val messagesArr = obj.optJSONArray("messages")
        val latestMsgObj = if (messagesArr != null && messagesArr.length() > 0) {
            messagesArr.optJSONObject(messagesArr.length() - 1)
        } else {
            null
        }
        val parsedOtp = obj.optString("otp", "").trim().ifBlank {
            latestMsgObj?.optString("otp", "")?.trim().orEmpty()
        }
        val parsedMessage = obj.optString("message", "").trim().ifBlank {
            latestMsgObj?.optString("message", "")?.trim().orEmpty()
        }
        return ArzenNumberData(
            id = obj.optLong("id", 0L),
            number = rawNumber,
            fullNumber = fullNumber,
            nationalNumber = national,
            noPlusNumber = noPlus,
            dial = obj.optString("dial", ""),
            country = obj.optString("country", "Unknown"),
            operator = obj.optString("operator", ""),
            service = obj.optString("service", "Facebook"),
            status = obj.optString("status", "pending").lowercase(),
            otp = parsedOtp,
            message = parsedMessage,
            range = obj.optString("range", ""),
            createdAt = obj.optLong("created_at", 0L),
            expiresAt = obj.optLong("expires_at", 0L)
        )
    }

    private fun parseNameCountArray(arr: JSONArray?): List<Pair<String, Int>> {
        if (arr == null) return emptyList()
        val list = mutableListOf<Pair<String, Int>>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name", "").trim()
            val c = o.optInt("c", 0)
            if (name.isNotEmpty()) list.add(name to c)
        }
        return list
    }

    private fun isFacebookService(name: String): Boolean {
        val lower = name.trim().lowercase()
        return lower == "facebook" || lower == "fb" || lower.contains("facebook")
    }

    companion object {
        private const val BASE_URL = "http://arzensms.com/api/v1"
    }
}
