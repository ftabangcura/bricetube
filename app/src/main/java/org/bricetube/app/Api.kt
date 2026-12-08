package org.bricetube.app

import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

data class Player(val label: String, val path: String, val videos: Int)
data class Video(val id: Int, val title: String, val group: String, val live: Boolean)
data class Page(val total: Int, val items: List<Video>)
data class Group(val name: String, val count: Int)

/**
 * Talks to the player's JSON API. The server uses a session cookie; this signs in
 * with the saved username and password and signs in again whenever the server answers 401.
 */
object Api {
    /** Identifies this app to the server's live-channel sessions. */
    val viewer: String = UUID.randomUUID().toString().replace("-", "").take(12)

    @Volatile private var session: String? = null

    // The login itself must not follow its redirect or go through the 401 retry.
    private val bare = OkHttpClient.Builder()
        .followRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(Interceptor { chain ->
            var response = chain.proceed(withSession(chain.request()))
            if (response.code == 401 && Store.user.isNotEmpty() && login() == null) {
                response.close()
                response = chain.proceed(withSession(chain.request()))
            }
            response
        })
        .build()

    private fun withSession(request: Request): Request {
        val key = session ?: return request
        // Only ever send the cookie to the configured server.
        val server = Store.server.toHttpUrlOrNull() ?: return request
        if (request.url.host != server.host) return request
        return request.newBuilder().header("Cookie", "session=$key").build()
    }

    /** Signs in. Returns null on success, otherwise a message for the user. */
    @Synchronized
    fun login(): String? {
        session = null
        if (Store.server.toHttpUrlOrNull() == null) return if (Store.server.isEmpty()) "Enter the server address" else "The server address is not valid"
        val form = FormBody.Builder()
            .add("username", Store.user)
            .add("password", Store.password)
            .add("next", "/")
            .build()
        return try {
            bare.newCall(Request.Builder().url("${Store.server}/login").post(form).build()).execute().use { r ->
                val location = r.header("Location").orEmpty()
                when {
                    location.contains("error=locked") -> "Too many failed attempts. Try again in 15 minutes."
                    location.contains("error=bad") -> "Wrong username or password"
                    r.code in 300..399 -> {
                        // No cookie means the server has no login configured; that is fine.
                        session = r.headers("Set-Cookie").firstNotNullOfOrNull {
                            Regex("session=([a-f0-9]{64})").find(it)?.groupValues?.get(1)
                        }
                        null
                    }
                    else -> "Unexpected answer from the server (${r.code})"
                }
            }
        } catch (e: IOException) {
            "Cannot reach the server: ${e.message}"
        }
    }

    private fun get(path: String): String =
        client.newCall(Request.Builder().url(Store.server + path).build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException(errorOf(body) ?: "Server answered ${r.code}")
            body
        }

    private fun errorOf(body: String) = try { JSONObject(body).optString("error").ifEmpty { null } } catch (_: Exception) { null }

    fun players(): List<Player> {
        val a = JSONArray(get("/api/players"))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { Player(it.getString("label"), it.getString("path"), it.optInt("videos")) }
    }

    /** [base] is "" for the main player, otherwise "/name". */
    fun videos(base: String, query: String, group: String, offset: Int, limit: Int = 200): Page {
        val url = (Store.server + base + "/api/videos").toHttpUrl().newBuilder()
            .addQueryParameter("q", query).addQueryParameter("group", group)
            .addQueryParameter("offset", offset.toString()).addQueryParameter("limit", limit.toString())
            .build()
        val o = JSONObject(client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException(errorOf(body) ?: "Server answered ${r.code}")
            body
        })
        val a = o.getJSONArray("items")
        return Page(o.getInt("total"), (0 until a.length()).map { a.getJSONObject(it) }.map {
            Video(it.getInt("id"), it.getString("title"), it.optString("group"), it.optBoolean("live"))
        })
    }

    fun groups(base: String): List<Group> {
        val a = JSONArray(get("$base/api/groups"))
        return (0 until a.length()).map { a.getJSONObject(it) }.map { Group(it.getString("name"), it.optInt("count")) }
    }

    fun streamUrl(base: String, id: Int) = "${Store.server}$base/stream/$id"

    /** Starts a live channel on the server and returns the address of its HLS playlist. */
    fun startLive(base: String, id: Int): String {
        val request = Request.Builder().url("${Store.server}$base/api/watch?id=$id&v=$viewer")
            .post(ByteArray(0).toRequestBody()).build()
        client.newCall(request).execute().use { r ->
            val body = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw IOException(errorOf(body) ?: "Server answered ${r.code}")
            return Store.server + JSONObject(body).getString("playlist")
        }
    }

    /** Lets the server free the live channel. Safe to call when nothing is running. */
    fun stopLive(base: String) {
        try {
            client.newCall(Request.Builder().url("${Store.server}$base/api/stop?v=$viewer").post(ByteArray(0).toRequestBody()).build())
                .execute().close()
        } catch (_: IOException) { }
    }
}
