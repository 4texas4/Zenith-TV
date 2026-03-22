package com.texas.tv

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.texas.tv.api.TmdbApi
import com.texas.tv.databinding.ActivityDetailBinding
import com.texas.tv.model.Episode
import com.texas.tv.model.Season
import java.net.URL

class DetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDetailBinding
    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaId = 0
    private var mediaType = "movie"
    private var seasons: List<Season> = emptyList()
    private var seasonIndex = 0
    private var selectedEpisode = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        mediaId = intent.getIntExtra("id", 0)
        mediaType = intent.getStringExtra("mediaType") ?: "movie"
        bindMetadata()
        if (mediaType == "movie") showMovieUi() else showTvUi()
        binding.btnBack.setOnClickListener { finish() }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) { finish(); return true }
        return super.onKeyDown(keyCode, event)
    }

    private fun bindMetadata() {
        binding.detailTitle.text = intent.getStringExtra("title") ?: ""
        binding.detailOverview.text = intent.getStringExtra("overview") ?: ""
        binding.detailYear.text = intent.getStringExtra("year") ?: ""
        val rating = intent.getDoubleExtra("rating", 0.0)
        binding.detailRating.text = "★ ${"%.1f".format(rating)}"
        val isMovie = mediaType == "movie"
        binding.detailTypeBadge.text = if (isMovie) "MOVIE" else "TV SERIES"
        binding.detailTypeBadge.setBackgroundColor(
            if (isMovie) 0xCCE50914.toInt() else 0xCC0070F3.toInt()
        )
        val posterUrl = intent.getStringExtra("posterUrl") ?: ""
        if (posterUrl.isNotEmpty()) {
            Thread {
                try {
                    val bmp = BitmapFactory.decodeStream(URL(posterUrl).openStream())
                    if (bmp != null) mainHandler.post { binding.detailPoster.setImageBitmap(bmp) }
                } catch (_: Exception) {}
            }.start()
        }
        val backdropUrl = intent.getStringExtra("backdropUrl") ?: ""
        if (backdropUrl.isNotEmpty()) {
            Thread {
                try {
                    val bmp = BitmapFactory.decodeStream(URL(backdropUrl).openStream())
                    if (bmp != null) mainHandler.post { binding.detailBackdrop.setImageBitmap(bmp) }
                } catch (_: Exception) {}
            }.start()
        }
    }

    private fun showMovieUi() {
        binding.btnPlay.visibility = View.VISIBLE
        binding.btnPlay.setOnClickListener { launchPlayer() }
        binding.btnPlay.requestFocus()
    }

    private fun showTvUi() {
        binding.seasonRow.visibility = View.VISIBLE
        binding.labelEpisodes.visibility = View.VISIBLE
        binding.rvEpisodes.visibility = View.VISIBLE
        Thread {
            try {
                val fetched = TmdbApi.tvSeasons(mediaId)
                mainHandler.post {
                    seasons = fetched
                    if (seasons.isNotEmpty()) {
                        seasonIndex = 0
                        updateSeasonDisplay()
                        loadEpisodes()
                    }
                }
            } catch (e: Exception) { e.printStackTrace() }
        }.start()
        binding.btnSeasonPrev.setOnClickListener { stepSeason(-1) }
        binding.btnSeasonNext.setOnClickListener { stepSeason(+1) }
        binding.btnSeasonPrev.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN &&
                (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
            ) { stepSeason(-1); true } else false
        }
        binding.btnSeasonNext.setOnKeyListener { _, keyCode, event ->
            if (event.action == KeyEvent.ACTION_DOWN &&
                (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
            ) { stepSeason(+1); true } else false
        }
        listOf(binding.btnSeasonPrev, binding.btnSeasonNext).forEach { btn ->
            btn.setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.1f else 1f)
                    .scaleY(if (hasFocus) 1.1f else 1f).setDuration(120).start()
            }
        }
    }

    private fun stepSeason(delta: Int) {
        if (seasons.isEmpty()) return
        val next = (seasonIndex + delta).coerceIn(0, seasons.lastIndex)
        if (next == seasonIndex) return
        seasonIndex = next
        selectedEpisode = 1
        updateSeasonDisplay()
        loadEpisodes()
    }

    private fun updateSeasonDisplay() {
        val s = seasons[seasonIndex]
        binding.tvSeasonCurrent.text = s.name
        binding.tvSeasonCount.text = "${seasonIndex + 1} / ${seasons.size}"
        binding.btnSeasonPrev.alpha = if (seasonIndex == 0) 0.3f else 1f
        binding.btnSeasonNext.alpha = if (seasonIndex == seasons.lastIndex) 0.3f else 1f
    }

    private fun loadEpisodes() {
        val seasonNum = seasons[seasonIndex].seasonNumber
        Thread {
            try {
                val eps = TmdbApi.tvEpisodes(mediaId, seasonNum)
                mainHandler.post { bindEpisodes(eps) }
            } catch (e: Exception) { e.printStackTrace() }
        }.start()
    }

    private fun bindEpisodes(episodes: List<Episode>) {
        binding.rvEpisodes.layoutManager = LinearLayoutManager(this)
        binding.rvEpisodes.adapter = EpisodeAdapter(episodes) { ep ->
            selectedEpisode = ep.episodeNumber
            launchPlayer()
        }
    }

    private fun launchPlayer() {
        val seasonNum = if (seasons.isNotEmpty()) seasons[seasonIndex].seasonNumber else 1
        val url = if (mediaType == "movie") {
            "https://zenith-movies.vercel.app/?id=$mediaId"
        } else {
            "https://zenith-movies.vercel.app/?id=$mediaId&s=$seasonNum&e=$selectedEpisode"
        }
        startActivity(Intent(this, PlayerActivity::class.java).putExtra("url", url))
    }

    inner class EpisodeAdapter(
        private val items: List<Episode>,
        private val onPick: (Episode) -> Unit
    ) : RecyclerView.Adapter<EpisodeAdapter.VH>() {

        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            val number: TextView = view.findViewById(R.id.epNumber)
            val title: TextView = view.findViewById(R.id.epTitle)
            val overview: TextView = view.findViewById(R.id.epOverview)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(layoutInflater.inflate(R.layout.item_episode, parent, false))

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val ep = items[position]
            holder.number.text = "${ep.episodeNumber}"
            holder.title.text = ep.name
            holder.overview.text = ep.overview.ifEmpty { "No description available." }
            holder.itemView.setOnClickListener { onPick(ep) }
            holder.itemView.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN &&
                    (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)
                ) { onPick(ep); true } else false
            }
            holder.itemView.setOnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if (hasFocus) 1.02f else 1f)
                    .scaleY(if (hasFocus) 1.02f else 1f).setDuration(120).start()
            }
        }
    }
}
