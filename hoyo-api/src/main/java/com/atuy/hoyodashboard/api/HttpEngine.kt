package com.atuy.hoyodashboard.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

internal object HttpEngine {
    private val random = SecureRandom()
    private val jsonMediaType = "application/json; charset=UTF-8".toMediaType()
    const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 Chrome/130.0 Mobile Safari/537.36"

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(12, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(true)
        .build()

    data class RawResponse(
        val code: Int,
        val body: String,
        val headers: Map<String?, List<String>>
    )

    suspend fun execute(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        jsonBody: JSONObject? = null
    ): RawResponse = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        if (method == "POST") {
            val payload = (jsonBody?.toString() ?: "").toRequestBody(jsonMediaType)
            builder.post(payload)
        } else {
            builder.get()
        }
        client.newCall(builder.build()).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            val headerMap = mutableMapOf<String?, List<String>>()
            response.headers.toMultimap().forEach { (k, v) -> headerMap[k] = v }
            RawResponse(
                code = response.code,
                body = payload,
                headers = headerMap
            )
        }
    }

    fun overseasDynamicSecret(): String {
        val timestamp = System.currentTimeMillis() / 1000
        val alphabet = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val nonce = buildString(6) {
            repeat(6) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
        val seed = "salt=6s25p5ox5y14umn1p61aqyyvbvvl3lrt&t=$timestamp&r=$nonce"
        return "$timestamp,$nonce,${md5Hex(seed)}"
    }

    fun chineseDynamicSecret(bodyJson: String, params: Map<String, String>): String {
        val timestamp = System.currentTimeMillis() / 1000
        val nonce = (100001 + random.nextInt(100000)).toString()
        val query = params.toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }
        val seed = "salt=xV8v4Qu54lUKrEYFZkJhB8cuOh9Asafs&t=$timestamp&r=$nonce&b=$bodyJson&q=$query"
        return "$timestamp,$nonce,${md5Hex(seed)}"
    }

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return buildString(digest.size * 2) {
            for (b in digest) {
                val v = b.toInt() and 0xFF
                append(HEX_CHARS[v ushr 4])
                append(HEX_CHARS[v and 0x0F])
            }
        }
    }

    private val HEX_CHARS = charArrayOf(
        '0', '1', '2', '3', '4', '5', '6', '7',
        '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    )
}
