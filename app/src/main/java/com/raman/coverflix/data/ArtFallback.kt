package com.raman.coverflix.data

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Artwork that keeps working when the first source doesn't. Like Nuvio, every image has a chain of sources and the
 * next one is tried when one is missing or fails:
 *  - posters / backdrops: the title's own art, IMDb-keyed Metahub, then name lookups (Cinemeta; AniList, Kitsu and
 *    Jikan for anime);
 *  - title logos: TMDB (device language, English, no language), then Cinemeta's logo, then Metahub's logo, with the
 *    IMDb id found by exact name when the title has none.
 */
object ArtFallback {
    private const val METAHUB = "https://images.metahub.space"
    private val cache = ConcurrentHashMap<String, List<String>>()
    private val logoCache = ConcurrentHashMap<String, String>()
    private val probe = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS).build()

    fun direct(t: Title, landscape: Boolean): List<String> {
        val imdb = t.id.substringBefore(':').takeIf { it.startsWith("tt") }
        val poster = imdb?.let { "$METAHUB/poster/medium/$it/img" }
        val wide = imdb?.let { "$METAHUB/background/medium/$it/img" }
        val order = if (landscape) listOf(t.backdrop, wide, t.poster, poster) else listOf(t.poster, poster, t.backdrop)
        return order.filterNotNull().filter { it.isNotBlank() }.distinct()
    }

    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** Every replacement image found by name, best first. Empty when nothing matches exactly (a wrong film's art is never shown). */
    suspend fun search(t: Title, landscape: Boolean): List<String> {
        if (t.src == MANGA_SRC) return emptyList() // manga covers come with the title; a name lookup would find the anime
        val cacheKey = "${t.key}|$landscape"
        cache[cacheKey]?.let { return it }
        val out = LinkedHashSet<String>()
        if (t.kind == Kind.MOVIE || t.kind == Kind.SERIES) {
            cinemeta(t, if (t.kind == Kind.MOVIE) listOf("movie", "series") else listOf("series", "movie"))?.let { hit ->
                (if (landscape) listOf(hit.backdrop, hit.poster) else listOf(hit.poster, hit.backdrop)).forEach { if (!it.isNullOrBlank()) out.add(it) }
            }
        } else if (t.kind == Kind.ANIME) {
            val n = norm(t.name)
            softCall { AniList.search(t.name) }?.firstOrNull { norm(it.name) == n }?.let { h ->
                (if (landscape) listOf(h.backdrop, h.poster) else listOf(h.poster, h.backdrop)).forEach { if (!it.isNullOrBlank()) out.add(it) }
            }
            kitsuAnime(t.name)?.let { out.add(it) }
            softCall { Jikan.search(t.name) }?.firstOrNull { norm(it.name) == n }?.poster?.let { out.add(it) }
            // Many anime exist on IMDb too: Cinemeta by exact name gives a second chance.
            cinemeta(t, listOf("series", "movie"))?.let { hit -> listOfNotNull(hit.poster, hit.backdrop).forEach { out.add(it) } }
        }
        val list = out.toList()
        cache[cacheKey] = list
        return list
    }

    /** Exact-name (and year, when known) match in Cinemeta's catalogue. */
    private suspend fun cinemeta(t: Title, types: List<String>): Title? {
        for (type in types) {
            val hits = softCall { Addons.catalogRaw(Addons.CINEMETA, type, "top", mapOf("search" to t.name)) } ?: continue
            val same = hits.filter { norm(it.name) == norm(t.name) }
            same.firstOrNull { t.year.isBlank() || it.year.isBlank() || it.year == t.year }?.let { return it }
        }
        return null
    }

    private suspend fun kitsuAnime(name: String): String? = softCall {
        val arr = JSONObject(Http.get("https://kitsu.io/api/edge/anime?filter[text]=${Http.enc(name)}&page[limit]=5", headers = mapOf("Accept" to "application/vnd.api+json")))
            .optJSONArray("data") ?: return@softCall null
        val n = norm(name)
        (0 until arr.length()).map { arr.getJSONObject(it).optJSONObject("attributes") }.firstOrNull { a ->
            a != null && listOfNotNull(a.str("canonicalTitle"), a.optJSONObject("titles")?.str("en"), a.optJSONObject("titles")?.str("en_jp")).any { norm(it) == n }
        }?.optJSONObject("posterImage")?.let { it.str("large") ?: it.str("original") }
    }

    private suspend fun reachable(url: String): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            probe.newCall(Request.Builder().url(url).head().build()).execute().use { it.isSuccessful }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { false }
    }

    /**
     * A transparent title logo from the sources that don't need a TMDB key: Cinemeta's logo, then Metahub's, each
     * checked to really exist. Run after TMDB (see [Tmdb.logo]). Null when none has one.
     */
    suspend fun logo(t: Title): String? {
        if (t.kind == Kind.FREE || t.src == MANGA_SRC) return null
        logoCache[t.key]?.let { return it.ifEmpty { null } }
        var imdb = t.id.substringBefore(':').takeIf { it.startsWith("tt") }
        if (imdb == null) {
            val types = if (t.kind == Kind.MOVIE) listOf("movie", "series") else listOf("series", "movie")
            imdb = cinemeta(t, types)?.id?.takeIf { it.startsWith("tt") }
        }
        val id = imdb ?: return null
        var found = ""
        for (type in listOf(if (t.kind == Kind.MOVIE) "movie" else "series", if (t.kind == Kind.MOVIE) "series" else "movie")) {
            val fromMeta = softCall {
                JSONObject(Http.get("${Addons.CINEMETA}/meta/$type/$id.json", 10_000)).optJSONObject("meta")?.str("logo")
            }
            if (fromMeta != null && reachable(fromMeta)) { found = fromMeta; break }
        }
        if (found.isEmpty()) "$METAHUB/logo/medium/$id/img".let { if (reachable(it)) found = it }
        logoCache[t.key] = found
        return found.ifEmpty { null }
    }
}
