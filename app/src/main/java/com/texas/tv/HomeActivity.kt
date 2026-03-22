package com.texas.tv

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.texas.tv.api.TmdbApi
import com.texas.tv.model.MediaItem
import com.texas.tv.ui.MediaAdapter

class HomeActivity : AppCompatActivity() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var searchOverlayVisible = false

    // Rows in fixed screen order — set in onCreate, never reordered
    private lateinit var rvTrending: RecyclerView
    private lateinit var rvMovies: RecyclerView
    private lateinit var rvTv: RecyclerView
    private val rows get() = listOf(rvTrending, rvMovies, rvTv)

    private var currentRow = 0
    private val rowPos = intArrayOf(0, 0, 0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        makeFullscreen()
        setContentView(R.layout.activity_home)

        rvTrending = findViewById(R.id.rvTrending)
        rvMovies   = findViewById(R.id.rvMovies)
        rvTv       = findViewById(R.id.rvTv)

        setupSearch()
        loadAllRows()
    }

    private fun makeFullscreen() {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        )
    }

    // ── All D-pad is handled here — no Android focus engine for rows ──────────
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val code = event.keyCode

        // Search overlay open — only intercept Back
        if (searchOverlayVisible) {
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                hideSearchOverlay(); return true
            }
            return super.dispatchKeyEvent(event)
        }

        // Search input focused — let it handle typing; Back returns to rows
        if (currentFocus?.id == R.id.searchInput) {
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE
                || code == KeyEvent.KEYCODE_DPAD_DOWN) {
                focusCard(rows[currentRow], rowPos[currentRow])
                return true
            }
            return super.dispatchKeyEvent(event)
        }

        when (code) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val rv = rows[currentRow]
                val max = (rv.adapter?.itemCount ?: 1) - 1
                if (rowPos[currentRow] < max) {
                    rowPos[currentRow]++
                    focusCard(rv, rowPos[currentRow])
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                val rv = rows[currentRow]
                if (rowPos[currentRow] > 0) {
                    rowPos[currentRow]--
                    focusCard(rv, rowPos[currentRow])
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (currentRow < rows.size - 1) {
                    currentRow++
                    rowPos[currentRow] = 0
                    focusCard(rows[currentRow], 0)
                    scrollToRow(currentRow)
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                if (currentRow > 0) {
                    currentRow--
                    rowPos[currentRow] = 0
                    focusCard(rows[currentRow], 0)
                    scrollToRow(currentRow)
                } else {
                    // Already on top row — go to search bar
                    findViewById<EditText>(R.id.searchInput)?.requestFocus()
                }
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                rows[currentRow]
                    .findViewHolderForAdapterPosition(rowPos[currentRow])
                    ?.itemView?.performClick()
                return true
            }
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                finish(); return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    // Smooth-scroll to position then request focus on the card view
    private fun focusCard(rv: RecyclerView, pos: Int) {
        rv.smoothScrollToPosition(pos)
        mainHandler.postDelayed({
            val vh = rv.findViewHolderForAdapterPosition(pos)
            if (vh != null) {
                vh.itemView.requestFocus()
            } else {
                rv.scrollToPosition(pos)
                mainHandler.postDelayed({
                    rv.findViewHolderForAdapterPosition(pos)?.itemView?.requestFocus()
                }, 80)
            }
        }, 60)
    }

    // Smooth-scroll the outer ScrollView so the active row is visible
    private fun scrollToRow(rowIndex: Int) {
        val scroll = findViewById<android.widget.ScrollView>(R.id.rowsScroll) ?: return
        val density = resources.displayMetrics.density
        val rowBlockPx = (280 * density).toInt() // 40dp label + 240dp RV
        scroll.smoothScrollTo(0, rowIndex * rowBlockPx)
    }

    // ── Load rows ─────────────────────────────────────────────────────────────
    private fun loadAllRows() {
        loadRow(rvTrending) { TmdbApi.trendingAll() }
        loadRow(rvMovies)   { TmdbApi.popularMovies() }
        loadRow(rvTv)       { TmdbApi.popularTv() }
    }

    private fun loadRow(rv: RecyclerView, fetch: () -> List<MediaItem>) {
        Thread {
            try {
                val items = fetch()
                mainHandler.post { bindRow(rv, items) }
            } catch (e: Exception) { e.printStackTrace() }
        }.start()
    }

    private fun bindRow(rv: RecyclerView, items: List<MediaItem>) {
        rv.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rv.clipChildren = false
        rv.clipToPadding = false
        rv.isFocusable = false
        rv.isFocusableInTouchMode = false
        rv.adapter = MediaAdapter(items) { openDetail(it) }

        // Auto-focus top-left card once the first row (trending) loads
        if (rv === rvTrending) {
            mainHandler.postDelayed({ focusCard(rvTrending, 0) }, 200)
        }
    }

    // ── Search overlay ────────────────────────────────────────────────────────
    private fun setupSearch() {
        val input = findViewById<EditText>(R.id.searchInput)
        input.setOnEditorActionListener { _, actionId, event ->
            val isSearch = actionId == EditorInfo.IME_ACTION_SEARCH
            val isEnter  = event?.keyCode == KeyEvent.KEYCODE_ENTER
                        && event.action == KeyEvent.ACTION_DOWN
            if (isSearch || isEnter) {
                val query = input.text.toString().trim()
                if (query.isNotEmpty()) {
                    (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                        .hideSoftInputFromWindow(input.windowToken, 0)
                    input.clearFocus()
                    showSearchOverlay(query)
                }
                true
            } else false
        }
    }

    private fun showSearchOverlay(query: String) {
        val overlay    = findViewById<View>(R.id.searchOverlay)
        val homeContent = findViewById<android.view.ViewGroup>(R.id.homeContent)
        val rvSearch   = findViewById<RecyclerView>(R.id.rvSearchOverlay)
        val labelQuery = findViewById<TextView>(R.id.labelSearchQuery)

        labelQuery.text = "Results for \"$query\""
        overlay.visibility = View.VISIBLE
        searchOverlayVisible = true
        homeContent.descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS

        findViewById<View>(R.id.btnSearchClose).setOnClickListener { hideSearchOverlay() }

        Thread {
            try {
                val results = TmdbApi.search(query)
                mainHandler.post {
                    rvSearch.layoutManager = GridLayoutManager(this, 5)
                    rvSearch.clipChildren = false
                    rvSearch.clipToPadding = false
                    rvSearch.adapter = MediaAdapter(results) { openDetail(it) }
                    mainHandler.postDelayed({ rvSearch.requestFocus() }, 120)
                }
            } catch (e: Exception) { e.printStackTrace() }
        }.start()
    }

    private fun hideSearchOverlay() {
        val overlay    = findViewById<View>(R.id.searchOverlay)
        val homeContent = findViewById<android.view.ViewGroup>(R.id.homeContent)
        val rvSearch   = findViewById<RecyclerView>(R.id.rvSearchOverlay)
        overlay.visibility = View.GONE
        rvSearch.adapter = null
        searchOverlayVisible = false
        homeContent.descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
        findViewById<EditText>(R.id.searchInput)?.text?.clear()
        focusCard(rows[currentRow], rowPos[currentRow])
    }

    // ── Open detail ───────────────────────────────────────────────────────────
    private fun openDetail(item: MediaItem) {
        startActivity(Intent(this, DetailActivity::class.java).apply {
            putExtra("id",          item.id)
            putExtra("title",       item.title)
            putExtra("overview",    item.overview)
            putExtra("posterUrl",   item.posterUrl)
            putExtra("backdropUrl", item.backdropUrl)
            putExtra("mediaType",   item.mediaType)
            putExtra("rating",      item.voteAverage)
            putExtra("year",        item.releaseDate.take(4))
        })
    }
}
