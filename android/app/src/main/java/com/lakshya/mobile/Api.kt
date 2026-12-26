package com.lakshya.mobile

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

class ApiException(val code: Int, message: String) : Exception(message)

data class JobBrief(val title: String, val company: String, val location: String, val url: String, val snippet: String)
data class Approval(
    val id: Long, val status: String, val matchReasons: String, val applyState: String?, val applyNote: String?,
    val applyAttempts: Int, val supported: Boolean, val job: JobBrief?, val resumeLabel: String?, val resumeAuto: Boolean
)
data class Alert(val id: Long, val title: String, val body: String, val createdAt: String, val read: Boolean)

/** What Lakshya said about a pairing code. */
sealed interface PairResult {
    data class Paired(val key: String, val deviceName: String) : PairResult
    data class Wrong(val triesLeft: Int) : PairResult
    data class Refused(val message: String) : PairResult
}

/** Lakshya backend client, authenticated with a device key. */
class Api(private val baseUrl: String, private val key: String) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(75, TimeUnit.SECONDS).build()

    private suspend fun call(method: String, path: String, body: JSONObject? = null): String = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(baseUrl.trimEnd('/') + "/api" + path).header("Authorization", "Bearer $key")
        if (method == "GET") builder.get()
        else builder.method(method, (body?.toString() ?: "").toRequestBody("application/json".toMediaType()))
        client.newCall(builder.build()).execute().use { res ->
            val text = res.body?.string() ?: ""
            if (!res.isSuccessful) {
                val detail = runCatching { JSONObject(text).optString("detail") }.getOrNull().orEmpty()
                throw ApiException(res.code, when {
                    res.code == 401 || res.code == 403 -> "This phone's key was refused. Create a new key in Lakshya: Settings, Connected devices."
                    detail.isNotBlank() -> detail
                    else -> "Lakshya returned an error (HTTP ${res.code})."
                })
            }
            text
        }
    }

    suspend fun approvals(): List<Approval> {
        val a = JSONArray(call("GET", "/approvals"))
        return (0 until a.length()).map { parseApproval(a.getJSONObject(it)) }
    }
    suspend fun approve(id: Long) { call("POST", "/approvals/$id/approve") }
    suspend fun skip(id: Long) { call("POST", "/approvals/$id/skip") }
    suspend fun retry(id: Long) { call("POST", "/autoapply/$id/retry") }
    suspend fun mode(): String = JSONObject(call("GET", "/autoapply/mode")).optString("mode", "PRACTICE")
    suspend fun setMode(mode: String): String =
        JSONObject(call("PUT", "/autoapply/mode", JSONObject().put("mode", mode))).optString("mode", mode)
    suspend fun alerts(): Pair<List<Alert>, Int> {
        val o = JSONObject(call("GET", "/notifications"))
        val a = o.getJSONArray("items")
        return (0 until a.length()).map { parseAlert(a.getJSONObject(it)) } to o.optInt("unread")
    }
    suspend fun markAllRead() { call("POST", "/notifications/read-all") }

    companion object {
        /**
         * Exchanges a 6-digit pairing code (shown in Lakshya: Settings, Connected devices) for this phone's device key.
         * No key is needed yet: the short-lived, single-use code is the credential. Network problems are thrown.
         */
        suspend fun pair(baseUrl: String, code: String): PairResult = withContext(Dispatchers.IO) {
            val client = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(75, TimeUnit.SECONDS).build()
            val request = Request.Builder().url(baseUrl.trimEnd('/') + "/api/pair")
                .post(JSONObject().put("code", code).toString().toRequestBody("application/json".toMediaType())).build()
            client.newCall(request).execute().use { res ->
                val o = runCatching { JSONObject(res.body?.string() ?: "") }.getOrNull()
                when {
                    res.isSuccessful && o != null && o.optString("key").isNotBlank() ->
                        PairResult.Paired(o.getString("key"), o.optString("deviceName", "this phone"))
                    res.code == 400 && o != null && o.has("triesLeft") -> PairResult.Wrong(o.optInt("triesLeft"))
                    o != null && o.optString("message").isNotBlank() -> PairResult.Refused(o.getString("message"))
                    res.code == 404 -> PairResult.Refused("This Lakshya is too old for pairing codes. Update it, or use a device key.")
                    else -> PairResult.Refused("Lakshya returned an error (HTTP ${res.code}).")
                }
            }
        }
        private fun str(o: JSONObject, k: String) = if (o.isNull(k)) "" else o.optString(k, "")
        private fun opt(o: JSONObject, k: String) = if (o.isNull(k)) null else o.optString(k)
        fun parseApproval(o: JSONObject) = Approval(
            o.getLong("id"), str(o, "status"), str(o, "matchReasons"), opt(o, "applyState"), opt(o, "applyNote"),
            o.optInt("applyAttempts"), o.optBoolean("autoApplySupported"),
            o.optJSONObject("job")?.let { j -> JobBrief(str(j, "title"), str(j, "company"), str(j, "location"), str(j, "url"), str(j, "snippet")) },
            o.optJSONObject("resume")?.let { r -> str(r, "label").ifBlank { null } }, o.optJSONObject("resume")?.optBoolean("auto") ?: true
        )
        fun parseAlert(o: JSONObject) = Alert(o.getLong("id"), str(o, "title"), str(o, "body"), str(o, "createdAt"), !o.isNull("readAt"))

        /** Plain-language error for the screen. */
        fun friendly(e: Throwable, baseUrl: String): String = when (e) {
            is ApiException -> e.message ?: "Request failed"
            is ConnectException, is SocketTimeoutException, is UnknownHostException, is NoRouteToHostException ->
                "Can't reach Lakshya at $baseUrl. Check your internet connection and try again: a free server can take up to a minute to wake up. If you run Lakshya on your own computer, make sure it is on and on the same Wi-Fi."
            else -> e.message ?: "Something went wrong"
        }
    }
}
