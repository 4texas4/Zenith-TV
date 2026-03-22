package com.texas.tv.api

import com.texas.tv.model.Episode
import com.texas.tv.model.MediaItem
import com.texas.tv.model.Season
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// ─────────────────────────────────────────────────────────────────────────────
// Lightweight TMDB v3 client — no third-party HTTP lib needed
// ─────────────────────────────────────────────────────────────────────────────
object TmdbApi {

    private const val BASE = "https://api.themoviedb.org/3"
    const val API_KEY = "3a73619bbb8fc6d47742d1b5b2b707b5"

    // ── Raw GET ───────────────────────────────────────────────────────────────
    private fun get(path: String): JSONObject {
        val sep = if (path.contains('?')) "&" else "?"
        val url = URL("$BASE$path${sep}api_key=$API_KEY")
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Accept", "application/json")
        return try {
            val body = BufferedReader(InputStreamReader(conn.inputStream)).readText()
            JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    // ── Parse a single result object into MediaItem ───────────────────────────
    private fun parseItem(obj: JSONObject, forcedType: String? = null): MediaItem {
        val type = forcedType ?: obj.optString("media_type", "movie")
        val title = if (type == "tv") obj.optString("name", obj.optString("title", ""))
                    else obj.optString("title", obj.optString("name", ""))
        val releaseDate = if (type == "tv") obj.optString("first_air_date", "")
                          else obj.optString("release_date", "")
        return MediaItem(
            id           = obj.getInt("id"),
            title        = title,
            overview     = obj.optString("overview", ""),
            posterPath   = obj.optString("poster_path").takeIf { it.isNotEmpty() },
            backdropPath = obj.optString("backdrop_path").takeIf { it.isNotEmpty() },
            mediaType    = type,
            voteAverage  = obj.optDouble("vote_average", 0.0),
            releaseDate  = releaseDate
        )
    }

    // ── Parse results array ───────────────────────────────────────────────────
    private fun parseList(json: JSONObject, forcedType: String? = null): List<MediaItem> {
        val arr = json.getJSONArray("results")
        return (0 until arr.length())
            .map { parseItem(arr.getJSONObject(it), forcedType) }
            .filter { it.title.isNotEmpty() }
    }

    // ── Public endpoints ──────────────────────────────────────────────────────

    fun trendingAll(): List<MediaItem> =
        parseList(get("/trending/all/day"))

    fun popularMovies(): List<MediaItem> =
        parseList(get("/movie/popular"), "movie")

    fun popularTv(): List<MediaItem> =
        parseList(get("/tv/popular"), "tv")

    fun search(query: String): List<MediaItem> {
        val q = URLEncoder.encode(query, "UTF-8")
        return parseList(get("/search/multi?query=$q"))
            .filter { it.mediaType == "movie" || it.mediaType == "tv" }
    }

    // ── TV seasons for a show ─────────────────────────────────────────────────
    fun tvSeasons(showId: Int): List<Season> {
        val json = get("/tv/$showId")
        val arr = json.optJSONArray("seasons") ?: return emptyList()
        return (0 until arr.length()).mapNotNull {
            val s = arr.getJSONObject(it)
            val num = s.optInt("season_number", 0)
            if (num == 0) null  // skip "Specials" season 0
            else Season(
                seasonNumber = num,
                name         = s.optString("name", "Season $num"),
                episodeCount = s.optInt("episode_count", 0)
            )
        }
    }

    // ── Episodes for a season ─────────────────────────────────────────────────
    fun tvEpisodes(showId: Int, seasonNumber: Int): List<Episode> {
        val json = get("/tv/$showId/season/$seasonNumber")
        val arr = json.optJSONArray("episodes") ?: return emptyList()
        return (0 until arr.length()).map {
            val e = arr.getJSONObject(it)
            Episode(
                episodeNumber = e.optInt("episode_number", it + 1),
                name          = e.optString("name", "Episode ${it + 1}"),
                overview      = e.optString("overview", "")
            )
        }
    }
}
