package com.raman.coverflix.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * IMDb ratings for movies and series, the way Nuvio shows them. The TMDB id is mapped to an IMDb id, then the rating
 * comes from Cinemeta, then from imdbapi.dev (live IMDb data, has ratings for titles that came out this week). A brand
 * new release that IMDb hasn't rated yet falls back to TMDB's audience score, exactly like Nuvio does, so new titles
 * are never left blank.
 *
 * Results are kept in memory and on disk, so cards show their rating instantly on the next launch. Real IMDb ratings
 * are kept for 3 days, fallbacks and "no rating yet" for 12 hours (new releases get rated quickly).
 */
object Imdb {
    private val cache = ConcurrentHashMap<String, Double>()
    private val inFlight = ConcurrentHashMap<String, Deferred<Double?>>()
    /** Lookups outlive the card that asked (scrolling away doesn't waste a finished request). */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CrashGuard.handler)
    private val gate = Semaphore(6)
    private var disk: SharedPreferences? = null

    private const val LONG_TTL = 3L * 24 * 60 * 60 * 1000
    private const val SHORT_TTL = 12L * 60 * 60 * 1000
    /** TMDB scores from a handful of votes are noise: don't show one until enough people have rated. */
    private const val MIN_TMDB_VOTES = 15

    /** Loads the disk cache once (MainActivity.onCreate). Cheap: one SharedPreferences file. */
    fun init(c: Context) {
        if (disk != null) return
        val sp = c.applicationContext.getSharedPreferences("reikai_imdb", Context.MODE_PRIVATE)
        disk = sp
        val now = System.currentTimeMillis()
        val stale = ArrayList<String>()
        sp.all.forEach { (k, v) ->
            val parts = (v as? String)?.split('|') ?: return@forEach
            val value = parts.getOrNull(0)?.toDoubleOrNull() ?: return@forEach
            val at = parts.getOrNull(1)?.toLongOrNull() ?: 0L
            val real = parts.getOrNull(2) == "i"
            val ttl = if (real && value > 0) LONG_TTL else SHORT_TTL
            if (now - at < ttl) cache[k] = value else stale.add(k)
        }
        if (stale.isNotEmpty()) sp.edit().apply { stale.forEach { remove(it) } }.apply()
    }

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
        // The same title is often on screen in several rows at once: one lookup serves them all.
        val job = inFlight.computeIfAbsent(t.key) {
            scope.async(start = CoroutineStart.LAZY) {   // started by await(), after it is in the map
                val found = runCatching { gate.withPermit { lookup(t) } }.getOrNull()   // network error: not cached, retried later
                if (found != null) store(t.key, found.first, found.second)
                inFlight.remove(t.key)
                found?.first
            }
        }
        return job.await()?.takeIf { it > 0 }
    }

    private fun store(key: String, value: Double, real: Boolean) {
        cache[key] = value
        disk?.edit()?.putString(key, "$value|${System.currentTimeMillis()}|${if (real) "i" else "t"}")?.apply()
    }

    private class Ids(val imdb: String?, val tmdbScore: Double, val tmdbVotes: Int)

    /** IMDb id plus TMDB's own score for [t], in one TMDB call. */
    private suspend fun ids(t: Title): Ids? {
        if (t.id.startsWith("tt")) return Ids(t.id.substringBefore(':'), 0.0, 0)
        if (t.src.isNotEmpty() || t.id.toIntOrNull() == null) return null
        val type = if (t.kind == Kind.SERIES) "tv" else "movie"
        val o = JSONObject(Http.get("https://api.themoviedb.org/3/$type/${t.id}?api_key=$TMDB_KEY&append_to_response=external_ids"))
        val imdb = (o.optJSONObject("external_ids")?.optString("imdb_id") ?: o.optString("imdb_id")).takeIf { it.startsWith("tt") }
        return Ids(imdb, o.optDouble("vote_average", 0.0), o.optInt("vote_count"))
    }

    /** (rating, isRealImdb). 0.0 = nothing anywhere yet. Throws only when every source failed on the network. */
    private suspend fun lookup(t: Title): Pair<Double, Boolean> {
        val ids = ids(t) ?: return 0.0 to false
        var failure: Throwable? = null
        val id = ids.imdb
        if (id != null) {
            // 1) Cinemeta (the catalog Nuvio reads). Try the title's own type first, then the other one.
            val types = if (t.kind == Kind.SERIES) listOf("series", "movie") else listOf("movie", "series")
            for (type in types) {
                val r = runCatching {
                    JSONObject(Http.get("${Addons.CINEMETA}/meta/$type/$id.json", timeoutMs = 8_000)).optJSONObject("meta")
                        ?.optString("imdbRating")?.toDoubleOrNull()
                }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; if (!(it is HttpException && it.code == 404)) failure = it }
                    .getOrNull()
                if (r != null && r > 0) return r to true
            }
            // 2) imdbapi.dev: live IMDb data, usually rated within days of release.
            val r2 = runCatching {
                JSONObject(Http.get("https://api.imdbapi.dev/titles/$id", timeoutMs = 8_000)).optJSONObject("rating")
                    ?.optDouble("aggregateRating", 0.0)
            }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; if (!(it is HttpException && it.code == 404)) failure = it }
                .getOrNull()
            if (r2 != null && r2 > 0) return r2 to true
        }
        // 3) Not rated on IMDb yet (typical for this week's releases): TMDB's audience score, as Nuvio shows.
        val tmdb = if (ids.tmdbVotes >= MIN_TMDB_VOTES) ids.tmdbScore else 0.0
        if (tmdb > 0) return (Math.round(tmdb * 10) / 10.0) to false
        if (failure != null && id != null) throw failure!!
        return 0.0 to false
    }
}
