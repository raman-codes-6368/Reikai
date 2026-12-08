package com.raman.coverflix.data

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * IMDb ratings for movies and series (the same number Nuvio shows). IDs from TMDB are first mapped to an IMDb id, then
 * the rating comes from Cinemeta's metadata. Results are cached per title for the session; 0.0 means "no rating".
 */
object Imdb {
    private val cache = ConcurrentHashMap<String, Double>()
    private val gate = Semaphore(4)

    /** Only movies and series have an IMDb rating; anime keeps its AniList / MAL score. */
    fun applies(t: Title) = t.kind == Kind.MOVIE || t.kind == Kind.SERIES

    fun cached(t: Title): Double? {
        if (t.id.startsWith("tt") && t.rating > 0) return t.rating   // addon / Cinemeta catalogs already carry imdbRating
        return cache[t.key]?.takeIf { it > 0 }
    }

    fun known(t: Title) = cache.containsKey(t.key) || (t.id.startsWith("tt") && t.rating > 0)

    suspend fun rating(t: Title): Double? {
        if (!applies(t)) return null
        cached(t)?.let { return it }
        if (cache.containsKey(t.key)) return null
        val value = runCatching { gate.withPermit { lookup(t) } }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            .getOrNull() ?: return null   // network error: don't cache, try again next time
        cache[t.key] = value
        return value.takeIf { it > 0 }
    }

    /** IMDb id for [t]: its own id, or TMDB's external ids. Null when it can't be mapped. */
    private suspend fun imdbId(t: Title): String? {
        if (t.id.startsWith("tt")) return t.id
        if (t.src.isNotEmpty()) return null
        val type = if (t.kind == Kind.SERIES) "tv" else "movie"
        return JSONObject(Http.get("https://api.themoviedb.org/3/$type/${t.id}/external_ids?api_key=$TMDB_KEY"))
            .optString("imdb_id").takeIf { it.startsWith("tt") }
    }

    /** 0.0 = looked everywhere, no rating. Throws only when every source failed on the network. */
    private suspend fun lookup(t: Title): Double {
        val id = imdbId(t) ?: return 0.0
        var failure: Throwable? = null
        // 1) Cinemeta (the same catalog Nuvio uses). Try the title's own type first, then the other one.
        val types = if (t.kind == Kind.SERIES) listOf("series", "movie") else listOf("movie", "series")
        for (type in types) {
            val r = runCatching {
                JSONObject(Http.get("${Addons.CINEMETA}/meta/$type/$id.json")).optJSONObject("meta")
                    ?.optString("imdbRating")?.toDoubleOrNull()
            }.onFailure { if (!(it is HttpException && it.code == 404)) failure = it }.getOrNull()
            if (r != null && r > 0) return r
        }
        // 2) imdbapi.dev, for titles Cinemeta has no rating for.
        val r2 = runCatching {
            JSONObject(Http.get("https://api.imdbapi.dev/titles/$id")).optJSONObject("rating")?.optDouble("aggregateRating", 0.0)
        }.onFailure { if (!(it is HttpException && it.code == 404)) failure = it }.getOrNull()
        if (r2 != null && r2 > 0) return r2
        // Both answered but had nothing: really unrated. Both failed: let the caller retry later.
        if (failure != null && r2 == null) throw failure!!
        return 0.0
    }
}
