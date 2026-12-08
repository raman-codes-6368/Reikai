package com.raman.coverflix.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Network side of the anime page's seasons and episodes (the logic itself is in AnimeSeasons.kt).
 *
 * AniList is the spine: its relation graph gives the seasons and its schedule gives the released episode count.
 * Everything that makes an episode row nicer (names, air dates, filler flags) comes from other catalogues and is
 * layered on afterwards, so the list is on screen as soon as AniList has answered.
 */
object AnimeSeries {
    private const val TTL_MS = 60 * 60 * 1000L
    private const val JIKAN = "https://api.jikan.moe/v4"
    private const val JIKAN_MAX_PAGES = 6 // 100 episodes a page: 600 named episodes is plenty, and Jikan rate-limits hard
    private const val JIKAN_GAP_MS = 450L // keeps under Jikan's 3 requests / second

    private class Stamped<T>(val at: Long, val value: T) {
        fun fresh() = System.currentTimeMillis() - at < TTL_MS
    }

    private val entries = ConcurrentHashMap<Int, Stamped<AnimeEntry>>()
    private val chains = ConcurrentHashMap<Int, Stamped<List<Int>>>()
    private val jikanRows = ConcurrentHashMap<Int, Stamped<List<EpisodeInfo>>>()

    private fun remember(e: AnimeEntry) {
        // Never let a bare relation node overwrite a full record we already hold.
        if (e.detailed || entries[e.id]?.value?.detailed != true) entries[e.id] = Stamped(System.currentTimeMillis(), e)
    }

    private suspend fun gql(query: String, vars: JSONObject): JSONObject? {
        val body = JSONObject().put("query", query).put("variables", vars).toString()
        return JSONObject(Http.postJson(AniList.URL, body)).optJSONObject("data")
    }

    /** One entry in full (own relations included), cached for an hour. */
    suspend fun entry(id: Int): AnimeEntry? {
        entries[id]?.takeIf { it.fresh() && it.value.detailed }?.let { return it.value }
        val q = "query(\$id:Int){ Media(id:\$id,type:ANIME){ ${AnimeEntry.FULL_FIELDS} } }"
        val m = gql(q, JSONObject().put("id", id))?.optJSONObject("Media") ?: return null
        return AnimeEntry.fromJson(m)?.also(::remember)
    }

    /** The AniList entry for a MyAnimeList id (titles that came from Jikan). */
    suspend fun byMal(malId: Int): AnimeEntry? {
        val q = "query(\$id:Int){ Media(idMal:\$id,type:ANIME){ ${AnimeEntry.FULL_FIELDS} } }"
        val m = gql(q, JSONObject().put("id", malId))?.optJSONObject("Media") ?: return null
        return AnimeEntry.fromJson(m)?.also(::remember)
    }

    /** Up to 50 entries in full, one request. Failure answers with nothing: the walk just stops going deeper. */
    private suspend fun batch(ids: List<Int>): List<AnimeEntry> {
        val cached = ids.mapNotNull { id -> entries[id]?.takeIf { it.fresh() && it.value.detailed }?.value }
        val need = ids.filter { id -> cached.none { it.id == id } }
        if (need.isEmpty()) return cached
        val q = "query(\$ids:[Int]){ Page(perPage:50){ media(id_in:\$ids,type:ANIME){ ${AnimeEntry.FULL_FIELDS} } } }"
        val arr = try {
            gql(q, JSONObject().put("ids", JSONArray(need)))?.optJSONObject("Page")?.optJSONArray("media")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return cached
        val fetched = (0 until arr.length()).mapNotNull { AnimeEntry.fromJson(arr.getJSONObject(it)) }
        fetched.forEach(::remember)
        return cached + fetched
    }

    /**
     * Every entry of [root]'s franchise, in air order. The walked chain's ids are cached under every member, so
     * whichever season's page is opened next resolves instantly instead of walking again.
     */
    suspend fun series(root: AnimeEntry): List<AnimeEntry> {
        chains[root.id]?.takeIf { it.fresh() }?.let { hit ->
            val members = hit.value.mapNotNull { id -> if (id == root.id) root else entries[id]?.value }
            if (members.size == hit.value.size) return members.sortedWith(AIRING_ORDER)
        }
        val found = walkSeries(root) { ids -> batch(ids) }
        found.forEach(::remember)
        val ids = found.map { it.id }
        val stamp = Stamped(System.currentTimeMillis(), ids)
        ids.forEach { chains[it] = stamp }
        return found
    }

    private val zipRows = ConcurrentHashMap<Int, Stamped<List<EpisodeInfo>>>()

    /**
     * Names, thumbnails and air dates by AniList id from api.ani.zip (no key). AniList itself only has these for
     * some entries, so this fills the gaps. Numbered keys are the entry's own episodes; "S1" etc. are specials.
     */
    suspend fun aniZipEpisodes(anilistId: Int): List<EpisodeInfo> {
        zipRows[anilistId]?.takeIf { it.fresh() }?.let { return it.value }
        val episodes = JSONObject(Http.get("https://api.ani.zip/mappings?anilist_id=$anilistId"))
            .optJSONObject("episodes") ?: return emptyList()
        val out = episodes.keys().asSequence().toList().mapNotNull { key ->
            val n = key.toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            val o = episodes.optJSONObject(key) ?: return@mapNotNull null
            val titles = o.optJSONObject("title")
            EpisodeInfo(
                n,
                title = titles?.str("en") ?: titles?.str("x-jat"),
                still = o.str("image"),
                airDate = (o.str("airDate") ?: o.str("airdate"))?.take(10)
            )
        }.sortedBy { it.number }
        if (out.isNotEmpty()) zipRows[anilistId] = Stamped(System.currentTimeMillis(), out)
        return out
    }

    private val kitsuRows = ConcurrentHashMap<Int, Stamped<List<EpisodeInfo>>>()
    private const val KITSU = "https://kitsu.io/api/edge"
    private val KITSU_HEADERS = mapOf("Accept" to "application/vnd.api+json")

    /** Names, thumbnails and air dates from Kitsu, found through the MyAnimeList id. */
    suspend fun kitsuEpisodes(malId: Int): List<EpisodeInfo> {
        kitsuRows[malId]?.takeIf { it.fresh() }?.let { return it.value }
        val mapping = Http.get(
            "$KITSU/mappings?filter%5BexternalSite%5D=myanimelist%2Fanime&filter%5BexternalId%5D=$malId&include=item",
            headers = KITSU_HEADERS
        )
        val kitsuId = JSONObject(mapping).optJSONArray("included")?.optJSONObject(0)?.str("id") ?: return emptyList()
        val out = ArrayList<EpisodeInfo>()
        var offset = 0
        while (offset < 600) { // Kitsu pages are 20 rows
            val page = try {
                JSONObject(Http.get("$KITSU/anime/$kitsuId/episodes?page%5Blimit%5D=20&page%5Boffset%5D=$offset", headers = KITSU_HEADERS))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                break
            }
            val data = page.optJSONArray("data") ?: break
            for (i in 0 until data.length()) {
                val a = data.optJSONObject(i)?.optJSONObject("attributes") ?: continue
                val n = a.optInt("number").takeIf { it > 0 } ?: continue
                out += EpisodeInfo(
                    n,
                    title = a.str("canonicalTitle"),
                    still = a.optJSONObject("thumbnail")?.str("original"),
                    airDate = a.str("airdate")
                )
            }
            if (data.length() < 20) break
            offset += 20
        }
        if (out.isNotEmpty()) kitsuRows[malId] = Stamped(System.currentTimeMillis(), out)
        return out
    }

    /**
     * Episode names, air dates and filler / recap flags from MyAnimeList (through Jikan), numbered the way
     * MyAnimeList numbers the entry - which for AniList's per-cour entries is the entry's own 1..N.
     * Whatever pages arrived before a failure are kept: a partial list is still useful.
     */
    suspend fun jikanEpisodes(malId: Int): List<EpisodeInfo> {
        jikanRows[malId]?.takeIf { it.fresh() }?.let { return it.value }
        val out = ArrayList<EpisodeInfo>()
        var page = 1
        while (page <= JIKAN_MAX_PAGES) {
            val body = try {
                Http.get("$JIKAN/anime/$malId/episodes?page=$page")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                break
            }
            val (rows, more) = AnimeEpisodes.parseJikanPage(JSONObject(body))
            out += rows
            if (!more) break
            page++
            delay(JIKAN_GAP_MS)
        }
        if (out.isNotEmpty()) jikanRows[malId] = Stamped(System.currentTimeMillis(), out)
        return out
    }
}

/** The entry as a Reikai [Title], so it can be played, tracked and saved like any other anime. */
fun AnimeEntry.toTitle(): Title {
    val epLabel = episodes?.let { "$it eps" }
    val format = when (format) {
        "TV" -> "TV"; "TV_SHORT" -> "Short"; "MOVIE" -> "Movie"; "OVA" -> "OVA"; "ONA" -> "ONA"; "SPECIAL" -> "Special"; "MUSIC" -> "Music"
        else -> null
    }
    val released = startYear?.let { "%04d-%02d-%02d".format(it, (startMonth ?: 1), (startDay ?: 1)) } ?: ""
    return Title(
        id = id.toString(),
        kind = Kind.ANIME,
        name = displayName,
        overview = description,
        poster = cover,
        backdrop = banner ?: cover,
        year = year?.toString() ?: "",
        rating = score / 10.0,
        extra = listOfNotNull(format, epLabel).joinToString(" • "),
        src = AniList.SRC,
        status = statusLabel(status),
        released = released,
        malId = malId?.toString() ?: "",
        episodes = episodes ?: 0
    )
}
