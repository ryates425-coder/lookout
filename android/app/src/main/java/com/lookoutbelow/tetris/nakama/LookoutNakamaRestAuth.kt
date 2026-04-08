package com.lookoutbelow.tetris.nakama

import com.heroiclabs.nakama.DefaultSession
import com.heroiclabs.nakama.Session
import java.net.URLEncoder
import java.util.Base64
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/**
 * Nakama usernames must be unique cluster-wide. The lobby "screen name" can match another
 * player; append a stable device-derived suffix so `create=true` never collides.
 */
internal fun nakamaAuthUsername(displayName: String, deviceId: String): String {
    val slug =
        displayName
            .trim()
            .ifBlank { "Player" }
            .replace(Regex("[^a-zA-Z0-9]"), "")
            .take(16)
            .ifBlank { "p" }
    val idPart = deviceId.replace("-", "").takeLast(12).lowercase()
    return "${slug}_$idPart"
}

/**
 * Device auth over Nakama HTTP API on the **same** host:port as WebSocket (e.g. Azure 443).
 * [com.heroiclabs.nakama.DefaultClient] gRPC on a single HTTP ingress returns UNIMPLEMENTED.
 */
internal fun authenticateDeviceSessionRest(
    host: String,
    port: Int,
    useSsl: Boolean,
    serverKey: String,
    deviceId: String,
    username: String,
): Session {
    val scheme = if (useSsl) "https" else "http"
    val name =
        URLEncoder.encode(nakamaAuthUsername(username, deviceId), Charsets.UTF_8.name())
    val url =
        "$scheme://$host:$port/v2/account/authenticate/device?create=true&username=$name"
    val basic = Base64.getEncoder().encodeToString("$serverKey:".toByteArray(Charsets.UTF_8))
    val client =
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    val jsonBody = JSONObject().put("id", deviceId).toString()
    val body = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())
    val request =
        Request.Builder()
            .url(url)
            .header("Authorization", "Basic $basic")
            .post(body)
            .build()
    client.newCall(request).execute().use { resp ->
        val respText = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
            error("Nakama auth HTTP ${resp.code}: $respText")
        }
        val root = JSONObject(respText)
        val token = root.getString("token")
        val refresh = root.optString("refresh_token", "")
        return DefaultSession.restore(token, refresh)
    }
}
