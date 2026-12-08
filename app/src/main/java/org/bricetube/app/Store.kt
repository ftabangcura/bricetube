package org.bricetube.app

import android.content.Context
import android.content.SharedPreferences

/** Settings and watch progress, kept in the app's private storage. */
object Store {
    val DEFAULT_SERVER: String = BuildConfig.DEFAULT_SERVER
    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        sp = context.getSharedPreferences("vod", Context.MODE_PRIVATE)
    }

    var server: String
        get() = sp.getString("server", DEFAULT_SERVER)!!
        set(v) = sp.edit().putString("server", v.trim().trimEnd('/')).apply()
    var user: String
        get() = sp.getString("user", "")!!
        set(v) = sp.edit().putString("user", v.trim()).apply()
    var password: String
        get() = sp.getString("password", "")!!
        set(v) = sp.edit().putString("password", v).apply()

    

    // Progress is keyed by player and title, like the web page.
    fun position(key: String): Long = sp.getLong("p:$key", 0)
    fun done(key: String): Boolean = sp.getBoolean("d:$key", false)
    fun saveProgress(key: String, positionMs: Long, durationMs: Long, ended: Boolean) {
        val watched = ended || done(key) || (durationMs > 0 && positionMs.toDouble() / durationMs > 0.9)
        sp.edit().putLong("p:$key", if (ended) 0 else positionMs).putBoolean("d:$key", watched).apply()
    }
}
