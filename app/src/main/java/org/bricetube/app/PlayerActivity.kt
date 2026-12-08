package org.bricetube.app

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

/**
 * Plays a movie, episode or live channel with ExoPlayer.
 *
 * A channel panel can be opened over the picture (Up or Down while the controls are hidden,
 * or Menu / Guide). Picking an entry switches to it while the current one keeps playing until
 * the new one is ready. Channel Up / Down and Page Up / Down step through the list directly.
 */
class PlayerActivity : Activity() {
    private var player: ExoPlayer? = null
    private lateinit var playerView: PlayerView
    private lateinit var message: TextView
    private lateinit var nowPlaying: TextView
    private lateinit var base: String

    private var current: Video? = null
    private var key = ""
    private var live = false
    private var started = false
    private var request = 0 // ignores replies for a channel the user has already left
    private val handler = Handler(Looper.getMainLooper())
    private val saver = object : Runnable {
        override fun run() { save(false); handler.postDelayed(this, 5000) }
    }
    private val hideTitle = Runnable { nowPlaying.visibility = View.GONE }

    // The channel panel
    private lateinit var panel: LinearLayout
    private lateinit var panelList: ListView
    private lateinit var panelSearch: EditText
    private lateinit var panelCount: TextView
    private val items = ArrayList<Video>()
    private var total = 0
    private var loading = false
    private var ticket = 0 // ignores replies to searches that were replaced
    private var query = ""
    private var group = ""
    private val reload = Runnable { fetch(true) }

    private fun keyOf(v: Video) = "$base|${v.title}"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        base = intent.getStringExtra("base").orEmpty()
        query = intent.getStringExtra("q").orEmpty()
        group = intent.getStringExtra("group").orEmpty()
        val first = Video(intent.getIntExtra("id", -1), intent.getStringExtra("title").orEmpty(), group, intent.getBooleanExtra("live", false))

        val exo = ExoPlayer.Builder(this, DefaultRenderersFactory(this).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(OkHttpDataSource.Factory(Api.client)))
            .build()
        player = exo
        playerView = PlayerView(this).apply {
            this.player = exo
            controllerShowTimeoutMs = 4000
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            isFocusable = true
            requestFocus()
        }
        message = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(dp(48), dp(24), dp(48), dp(24))
        }
        nowPlaying = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            setBackgroundColor(0xAA000000.toInt())
            setPadding(dp(16), dp(8), dp(16), dp(8))
            visibility = View.GONE
        }
        buildPanel()

        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(playerView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(message, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            addView(nowPlaying, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START).apply { setMargins(dp(32), dp(24), 0, 0) })
            addView(panel, FrameLayout.LayoutParams(dp(520), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END))
        })

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_READY -> { message.visibility = View.GONE; started = true }
                    Player.STATE_BUFFERING -> if (!started) message.visibility = View.VISIBLE
                    Player.STATE_ENDED -> { save(true); finish() }
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                message.visibility = View.VISIBLE
                message.text = if (live) "The channel stopped. Press Up or Down to pick another."
                else "This video could not be played.\n${error.errorCodeName}"
            }
        })

        message.text = "${first.title}\n${if (first.live) "Starting channel…" else "Loading…"}"
        message.visibility = View.VISIBLE
        play(first)
        fetch(true)
    }

    // ---------- playing ----------

    /** Switches to [v]. The picture that is playing now stays up until the new one is ready. */
    private fun play(v: Video) {
        save(false)
        val wasLive = live
        val mine = ++request
        current = v
        live = v.live
        key = keyOf(v)
        showTitle(if (v.live) "${v.title}  ·  starting…" else v.title)
        (panelList.adapter as? BaseAdapter)?.notifyDataSetChanged()
        handler.removeCallbacks(saver)
        if (v.live) {
            background({ Api.startLive(base, v.id) }) { r ->
                if (mine != request) return@background
                r.onSuccess { open(it, true, 0); showTitle(v.title) }
                    .onFailure { showError(it.message ?: "Could not start the channel.") }
            }
        } else {
            if (wasLive) Thread { Api.stopLive(base) }.start() // the server frees a channel nobody watches
            val resume = Store.position(key)
            open(Api.streamUrl(base, v.id), false, if (resume > 5000) resume else 0)
            handler.postDelayed(saver, 5000)
        }
    }

    private fun open(url: String, isLive: Boolean, resumeMs: Long) {
        val exo = player ?: return
        message.visibility = View.GONE
        val item = MediaItem.Builder().setUri(url).apply { if (isLive) setMimeType(MimeTypes.APPLICATION_M3U8) }.build()
        exo.setMediaItem(item)
        if (resumeMs > 0) exo.seekTo(resumeMs)
        exo.prepare()
        exo.playWhenReady = true
    }

    private fun showError(text: String) {
        // A failed switch must not take the picture away if something is still playing.
        if (started && player?.playbackState == Player.STATE_READY) showTitle(text, 5000)
        else { message.text = text; message.visibility = View.VISIBLE }
    }

    private fun showTitle(text: String, ms: Long = 3000) {
        nowPlaying.text = text
        nowPlaying.visibility = View.VISIBLE
        handler.removeCallbacks(hideTitle)
        handler.postDelayed(hideTitle, ms)
    }

    private fun step(delta: Int) {
        if (items.isEmpty()) return
        val index = items.indexOfFirst { v -> v.id == current?.id }
        play(items[if (index < 0) 0 else (index + delta + items.size) % items.size])
    }

    private fun save(ended: Boolean) {
        val p = player ?: return
        if (live || p.duration <= 0 || p.playbackState == Player.STATE_IDLE) return
        Store.saveProgress(key, p.currentPosition, p.duration, ended)
    }

    // ---------- channel panel ----------

    private fun buildPanel() {
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xEE14141C.toInt())
            setPadding(dp(20), dp(24), dp(20), dp(16))
            visibility = View.GONE
        }
        panel.addView(label("Channels", 24f))
        panelSearch = tvField("Search (press OK to type)").apply {
            setText(query)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, _, _ -> panelList.requestFocus(); true }
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    if (s.toString().trim() == query) return
                    handler.removeCallbacks(reload); handler.postDelayed(reload, 400)
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        panel.addView(panelSearch, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        panelCount = label("", 14f, MUTED).apply { setPadding(0, dp(8), 0, dp(4)) }
        panel.addView(panelCount)

        panelList = ListView(this).apply {
            divider = null
            selector = selectorDrawable
            adapter = object : BaseAdapter() {
                override fun getCount() = items.size
                override fun getItem(i: Int) = items[i]
                override fun getItemId(i: Int) = items[i].id.toLong()
                override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                    val v = items[i]
                    val row = old as? TextView ?: TextView(this@PlayerActivity).apply {
                        textSize = 18f
                        setSingleLine()
                        ellipsize = TextUtils.TruncateAt.END
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                    }
                    val playing = v.id == current?.id
                    row.text = (if (playing) "▶  " else "") + v.title + if (v.live) "   LIVE" else ""
                    row.setTextColor(if (playing) 0xFF8C9EFF.toInt() else Color.WHITE)
                    return row
                }
            }
            setOnItemClickListener { _, _, i, _ -> play(items[i]); closePanel() }
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(v: AbsListView?, s: Int) {}
                override fun onScroll(v: AbsListView?, first: Int, visible: Int, all: Int) {
                    if (all > 0 && first + visible >= all - 10 && !loading && items.size < total) fetch(false)
                }
            })
        }
        panel.addView(panelList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun fetch(reset: Boolean) {
        val mine = ++ticket
        loading = true
        if (reset) query = panelSearch.text.toString().trim()
        val offset = if (reset) 0 else items.size
        background({ Api.videos(base, query, group, offset) }) { r ->
            if (mine != ticket) return@background
            loading = false
            r.onSuccess {
                if (reset) items.clear()
                items.addAll(it.items)
                total = it.total
                panelCount.text = if (total == 0) "Nothing found" else "%,d entries".format(total)
                (panelList.adapter as BaseAdapter).notifyDataSetChanged()
                if (reset && panel.visibility == View.VISIBLE) selectCurrent()
            }.onFailure { panelCount.text = "Could not load the list: ${it.message}" }
        }
    }

    private fun selectCurrent() {
        val index = items.indexOfFirst { v -> v.id == current?.id }
        if (index >= 0) panelList.setSelection(index)
    }

    private fun openPanel() {
        playerView.hideController()
        panel.visibility = View.VISIBLE
        panelList.requestFocus()
        selectCurrent()
    }

    private fun closePanel() {
        panel.visibility = View.GONE
        playerView.requestFocus()
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        // While the panel is open it handles its own keys (Back closes it).
        if (panel.visibility == View.VISIBLE) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_DOWN) {
            when (e.keyCode) {
                KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP -> { step(-1); return true }
                KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> { step(1); return true }
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_GUIDE, KeyEvent.KEYCODE_TV -> { openPanel(); return true }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN ->
                    // With the controls showing, Up and Down belong to them.
                    if (!playerView.isControllerFullyVisible) { openPanel(); return true }
            }
        }
        return super.dispatchKeyEvent(e)
    }

    @Deprecated("Back closes the panel before it leaves the player")
    override fun onBackPressed() {
        if (panel.visibility == View.VISIBLE) closePanel() else super.onBackPressed()
    }

    // ---------- lifecycle ----------

    override fun onStop() {
        super.onStop()
        handler.removeCallbacks(saver)
        save(false)
        player?.pause()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(saver)
        handler.removeCallbacks(hideTitle)
        handler.removeCallbacks(reload)
        player?.release()
        player = null
        // Free the live channel on the server as soon as we leave.
        if (live) Thread { Api.stopLive(base) }.start()
    }
}
