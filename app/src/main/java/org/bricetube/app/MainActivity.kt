package org.bricetube.app

import android.content.Intent
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.os.Bundle
import android.app.Activity

/** Lists the server's players; the settings panel opens first when the app cannot sign in. */
class MainActivity : Activity() {
    private companion object { const val SPLASH_MS = 2000L }
    private var players = listOf<Player>()
    private lateinit var status: TextView
    private lateinit var settings: LinearLayout
    private lateinit var list: ListView
    private lateinit var server: android.widget.EditText
    private lateinit var user: android.widget.EditText
    private lateinit var password: android.widget.EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.AppTheme) // leave the splash window behind
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) applyLaunchConfig()
        val root = page()

        root.addView(label(getString(R.string.app_name), 28f))
        status = label("", 16f, MUTED).apply { setPadding(0, dp(6), 0, dp(12)) }
        root.addView(status)

        server = tvField("Server address, e.g. https://vod.example.com").apply { setText(Store.server) }
        user = tvField("Username").apply { setText(Store.user) }
        password = tvField("Password", true).apply { setText(Store.password) }
        val signIn = tvButton("Save and sign in") { saveAndLoad() }
        settings = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            val gap = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }
            addView(server, gap); addView(user, gap); addView(password, gap)
            addView(signIn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(settings)

        list = ListView(this).apply {
            divider = null
            selector = selectorDrawable
            adapter = object : BaseAdapter() {
                override fun getCount() = players.size + 1
                override fun getItem(i: Int) = i
                override fun getItemId(i: Int) = i.toLong()
                override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                    val text = if (i < players.size) players[i].let { "${it.label}   (${"%,d".format(it.videos)} videos)" } else "Settings"
                    return (old as? TextView ?: TextView(this@MainActivity).apply {
                        textSize = 22f
                        setTextColor(Color.WHITE)
                        setPadding(dp(16), dp(16), dp(16), dp(16))
                    }).also {
                        it.text = text
                        it.setTextColor(if (i < players.size) Color.WHITE else MUTED)
                    }
                }
            }
            setOnItemClickListener { _, _, i, _ ->
                if (i < players.size) {
                    startActivity(Intent(this@MainActivity, BrowseActivity::class.java)
                        .putExtra("label", players[i].label)
                        .putExtra("base", if (players[i].path == "/") "" else players[i].path))
                } else showSettings(true)
            }
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val frame = android.widget.FrameLayout(this).apply { addView(root) }
        setContentView(frame)
        if (savedInstanceState == null) holdSplash(frame)
        if (Store.server.isEmpty()) {
            status.text = "Enter the address of your server to get started."
            showSettings(true)
        } else load()
    }

    // Settings passed as intent extras (adb shell am start ... --es server ...). The values are never logged,
    // and the extras are removed afterwards so they do not linger in the task's intent.
    private fun applyLaunchConfig(): Boolean {
        val extras = intent ?: return false
        val merged = LaunchConfig.merge(
            LaunchConfig.Settings(Store.server, Store.user, Store.password),
            extras.getStringExtra("server"), extras.getStringExtra("user"), extras.getStringExtra("password"),
        ) ?: return false
        Store.server = merged.server
        Store.user = merged.user
        Store.password = merged.password
        listOf("server", "user", "password").forEach { extras.removeExtra(it) }
        android.util.Log.i("VOD", "Settings applied from launch extras")
        return true
    }

    // The app is already open when the adb command arrives: use the new settings and reconnect.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!applyLaunchConfig()) return
        server.setText(Store.server)
        user.setText(Store.user)
        password.setText(Store.password)
        if (Store.server.isEmpty()) {
            status.text = "Enter the address of your server to get started."
            showSettings(true)
        } else load()
    }

    // Keeps the splash picture up for a moment while the list loads behind it.
    private fun holdSplash(frame: android.widget.FrameLayout) {
        val splash = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.splash_photo)
            scaleType = android.widget.ImageView.ScaleType.FIT_XY
            isFocusable = false
        }
        frame.addView(splash, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        splash.postDelayed({ frame.removeView(splash) }, SPLASH_MS)
    }

    private fun showSettings(show: Boolean) {
        settings.visibility = if (show) View.VISIBLE else View.GONE
        if (show) server.requestFocus() else list.requestFocus()
    }

    private fun saveAndLoad() {
        Store.server = server.text.toString()
        Store.user = user.text.toString()
        Store.password = password.text.toString()
        load()
    }

    private fun load() {
        status.text = "Connecting…"
        background({
            // Sign in first so a wrong password is reported as such rather than as a 401.
            Api.login()?.let { throw java.io.IOException(it) }
            Api.players()
        }) { result ->
            result.onSuccess {
                players = it
                status.text = Store.server
                showSettings(false)
            }.onFailure {
                players = emptyList()
                status.text = it.message ?: "Could not connect"
                showSettings(true)
            }
            (list.adapter as BaseAdapter).notifyDataSetChanged()
        }
    }
}
