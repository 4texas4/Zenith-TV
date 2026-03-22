package com.texas.tv.model

// ─── Core media item (works for both movie and TV from TMDB) ───────────────
data class MediaItem(
    val id: Int,
    val title: String,           // movie title or TV name
    val overview: String,
    val posterPath: String?,     // e.g. "/abc123.jpg"
    val backdropPath: String?,
    val mediaType: String,       // "movie" or "tv"
    val voteAverage: Double,
    val releaseDate: String      // first_air_date for TV
) {
    val posterUrl: String get() =
        if (posterPath != null) "https://image.tmdb.org/t/p/w500$posterPath"
        else ""

    val backdropUrl: String get() =
        if (backdropPath != null) "https://image.tmdb.org/t/p/w780$backdropPath"
        else ""

    val isMovie: Boolean get() = mediaType == "movie"
}

// ─── TV Season ────────────────────────────────────────────────────────────
data class Season(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int
)

// ─── TV Episode ───────────────────────────────────────────────────────────
data class Episode(
    val episodeNumber: Int,
    val name: String,
    val overview: String
)
