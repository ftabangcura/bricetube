package org.bricetube.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** Search, category filter and the list of videos for one player. */
class BrowseActivity : Activity() {
    private lateinit var base: String
    private val items = ArrayList<Video>()
    private var total = 0
    private var group = ""
    private var hideWatched = false
    private var ticket = 0       // ignores replies to searches that were replaced
    private var loading = false
    private var groups = listOf<Group>()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var search: android.widget.EditText
    private lateinit var count: TextView
    private lateinit var list: ListView
    private lateinit var groupButton: android.widget.Button
    private lateinit var watchedButton: android.widget.Button

    private fun key(v: Video) = "$base|${v.title}"
    private fun shown() = if (hideWatched) items.filter { v -> v.live || !Store.done(key(v)) } else items

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        base = intent.getStringExtra("base").orEmpty()
        val root = page()
        root.addView(label(intent.getStringExtra("label") ?: "Videos", 28f))

        search = tvField("Search (press OK to type)").apply {
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setOnEditorActionListener { _, _, _ -> list.requestFocus(); true }
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { handler.removeCallbacks(reload); handler.postDelayed(reload, 400) }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        groupButton = tvButton("All categories") { chooseGroup() }.apply { visibility = View.GONE }
        watchedButton = tvButton("Hide watched: off") {
            hideWatched = !hideWatched
            watchedButton.text = "Hide watched: ${if (hideWatched) "on" else "off"}"
            refresh()
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(8))
            addView(search, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val gap = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT).apply { leftMargin = dp(12) }
            addView(groupButton, gap)
            addView(watchedButton, LinearLayout.LayoutParams(gap))
        }
        root.addView(bar)
        count = label("", 15f, MUTED).apply { setPadding(0, 0, 0, dp(6)) }
        root.addView(count)

        list = ListView(this).apply {
            divider = null
            selector = selectorDrawable
            adapter = adapter()
            setOnItemClickListener { _, _, i, _ -> play(shown()[i]) }
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(v: AbsListView?, s: Int) {}
                override fun onScroll(v: AbsListView?, first: Int, visible: Int, all: Int) {
                    if (all > 0 && first + visible >= all - 15) loadMore()
                }
            })
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        list.requestFocus()

        background({ Api.groups(base) }) { r ->
            groups = r.getOrDefault(emptyList())
            groupButton.visibility = if (groups.size > 1) View.VISIBLE else View.GONE
        }
        reload.run()
    }

    override fun onResume() {
        super.onResume()
        refresh() // progress marks may have changed while playing
    }

    private val reload = Runnable { fetch(true) }

    private fun loadMore() { if (!loading && items.size < total) fetch(false) }

    private fun fetch(reset: Boolean) {
        val mine = ++ticket
        loading = true
        val q = search.text.toString().trim()
        val offset = if (reset) 0 else items.size
        background({ Api.videos(base, q, group, offset) }) { r ->
            if (mine != ticket) return@background
            loading = false
            r.onSuccess {
                if (reset) items.clear()
                items.addAll(it.items)
                total = it.total
                refresh()
                if (reset && total == 0) count.text = if (q.isEmpty() && group.isEmpty()) "No playlist loaded. Upload one from the web page." else "Nothing found"
            }.onFailure { count.text = "Could not load the list: ${it.message}" }
        }
    }

    private fun refresh() {
        if (total > 0) count.text = "%,d videos".format(total)
        (list.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private fun chooseGroup() {
        val names = listOf("All categories") + groups.map { "${it.name} (${"%,d".format(it.count)})" }
        AlertDialog.Builder(this).setTitle("Category").setItems(names.toTypedArray()) { _, i ->
            group = if (i == 0) "" else groups[i - 1].name
            groupButton.text = if (i == 0) "All categories" else group
            fetch(true)
        }.show()
    }

    private fun play(v: Video) {
        startActivity(Intent(this, PlayerActivity::class.java)
            .putExtra("base", base).putExtra("id", v.id).putExtra("title", v.title)
            .putExtra("live", v.live).putExtra("q", search.text.toString().trim()).putExtra("group", group))
    }

    private fun adapter() = object : BaseAdapter() {
        override fun getCount() = shown().size
        override fun getItem(i: Int) = shown()[i]
        override fun getItemId(i: Int) = shown()[i].id.toLong()
        override fun getView(i: Int, old: View?, parent: ViewGroup): View {
            val v = shown()[i]
            val row = old as? LinearLayout ?: LinearLayout(this@BrowseActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(16), dp(12), dp(16), dp(12))
                addView(TextView(context).apply { textSize = 20f; setTextColor(Color.WHITE); setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(context).apply { textSize = 15f }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(16) })
            }
            (row.getChildAt(0) as TextView).text = v.title
            (row.getChildAt(1) as TextView).apply {
                text = if (v.live) "LIVE" else if (Store.done(key(v))) "Watched" else ""
                setTextColor(if (v.live) 0xFFFF5252.toInt() else MUTED)
            }
            return row
        }
    }
}
