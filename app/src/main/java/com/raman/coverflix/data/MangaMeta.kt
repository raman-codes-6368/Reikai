package com.raman.coverflix.data

import kotlinx.coroutines.async
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** Manga / manhwa / manhua metadata from public sites, the way anime comes from AniList + Jikan. No keys needed. */
data class MangaInfo(
    val title: String,
    val altTitles: List<String> = emptyList(),
    val cover: String? = null,
    val banner: String? = null,
    val description: String = "",
    val score: Double = 0.0,           // 0..10
    val genres: List<String> = emptyList(),
    val status: String = "",           // Ongoing / Completed / Upcoming / ...
    val format: String = "",           // Manga / Manhwa / Manhua / Novel / One-shot
    val year: String = "",
    val chapters: Int = 0,
    val volumes: Int = 0,
    val authors: List<String> = emptyList(),
    val anilistId: String = "",
    val malId: String = "",
    val site: String = "",             // which site answered: AniList / MyAnimeList / Kitsu
    val url: String = "",              // page on that site
)

/** `Title.src` of a manga card, so shared poster cards and the hero know it isn't a movie or an anime. */
const val MANGA_SRC = "manga"

/** A web manga as a [Title] (kind ANIME is only a carrier; [Title.src] = [MANGA_SRC] marks it), so it can use the shared cards. */
fun MangaInfo.toTitle(): Title = Title(
    id = "$site:${anilistId.ifBlank { malId.ifBlank { title } }}", kind = Kind.ANIME, name = title, overview = description,
    poster = cover, backdrop = banner ?: cover, year = year, rating = score, extra = format.ifBlank { "Manga" },
    src = MANGA_SRC, type = "manga", status = status
)

object MangaMeta {
    val genreNames = listOf(
        "Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror", "Mystery", "Psychological", "Romance", "Sci-Fi",
        "Slice of Life", "Sports", "Supernatural", "Thriller"
    )

    private const val ANILIST_FIELDS = """
        id idMal title{romaji english native} synonyms coverImage{extraLarge large} bannerImage description(asHtml:false)
        averageScore chapters volumes format status startDate{year} genres countryOfOrigin
        staff(perPage:4,sort:RELEVANCE){edges{role node{name{full}}}} siteUrl isAdult
    """

    private fun alQuery(args: String) = """query(${'$'}page:Int,${'$'}search:String,${'$'}sort:[MediaSort]){
        Page(page:${'$'}page,perPage:24){ media(type:MANGA,${AdultGate.anilistArg}search:${'$'}search,sort:${'$'}sort$args){ $ANILIST_FIELDS } } }"""

    private suspend fun anilist(search: String?, sort: String, page: Int = 1, args: String = ""): List<MangaInfo> {
        val vars = JSONObject().put("page", page).put("sort", JSONArray().put(sort))
        if (search != null) vars.put("search", search)
        val body = JSONObject().put("query", alQuery(args)).put("variables", vars).toString()
        val arr = JSONObject(Http.postJson(AniList.URL, body)).optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media")
            ?: return emptyList()
        return (0 until arr.length()).mapNotNull { parseAniList(arr.getJSONObject(it)) }
    }

    private fun parseAniList(o: JSONObject): MangaInfo? {
        val t = o.optJSONObject("title")
        val title = t?.str("english") ?: t?.str("romaji") ?: return null
        val country = o.str("countryOfOrigin")
        val format = when {
            o.str("format") == "NOVEL" -> "Novel"
            o.str("format") == "ONE_SHOT" -> "One-shot"
            country == "KR" -> "Manhwa"
            country == "CN" || country == "TW" -> "Manhua"
            else -> "Manga"
        }
        val staff = o.optJSONObject("staff")?.optJSONArray("edges")?.let { a ->
            (0 until a.length()).mapNotNull { a.getJSONObject(it).optJSONObject("node")?.optJSONObject("name")?.str("full") }
        }.orEmpty().distinct()
        val alts = listOfNotNull(t?.str("romaji"), t?.str("english"), t?.str("native")) +
            (o.optJSONArray("synonyms")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotBlank() } } }.orEmpty())
        val cover = o.optJSONObject("coverImage")
        return MangaInfo(
            title = title, altTitles = alts.filter { it != title }.distinct(),
            cover = cover?.str("extraLarge") ?: cover?.str("large"), banner = o.str("bannerImage"),
            description = cleanHtml(o.str("description").orEmpty()),
            score = o.optDouble("averageScore", 0.0) / 10.0,
            genres = o.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty(),
            status = mangaStatus(o.str("status")), format = format,
            year = o.optJSONObject("startDate")?.optInt("year")?.takeIf { it > 0 }?.toString().orEmpty(),
            chapters = o.optInt("chapters"), volumes = o.optInt("volumes"), authors = staff,
            anilistId = o.optInt("id").toString(), malId = if (o.isNull("idMal")) "" else o.optInt("idMal").toString(),
            site = "AniList", url = o.str("siteUrl").orEmpty()
        )
    }

    // ── Jikan (MyAnimeList) ──
    private suspend fun jikan(path: String): List<MangaInfo> {
        val arr = JSONObject(Http.get("https://api.jikan.moe/v4$path")).optJSONArray("data") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val title = o.str("title_english") ?: o.str("title") ?: return@mapNotNull null
            val jpg = o.optJSONObject("images")?.optJSONObject("jpg")
            fun names(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { a.getJSONObject(it).str("name") } }.orEmpty()
            MangaInfo(
                title = title, altTitles = listOfNotNull(o.str("title"), o.str("title_japanese")).filter { it != title },
                cover = jpg?.str("large_image_url") ?: jpg?.str("image_url"),
                description = o.str("synopsis").orEmpty(), score = o.optDouble("score", 0.0),
                genres = names("genres") + names("themes"), status = mangaStatus(o.str("status")),
                format = when (o.str("type")) { "Manhwa" -> "Manhwa"; "Manhua" -> "Manhua"; "Novel", "Light Novel" -> "Novel"; "One-shot" -> "One-shot"; else -> "Manga" },
                year = o.optJSONObject("published")?.optJSONObject("prop")?.optJSONObject("from")?.optInt("year")?.takeIf { it > 0 }?.toString().orEmpty(),
                chapters = o.optInt("chapters"), volumes = o.optInt("volumes"),
                authors = names("authors").map { it.split(", ").reversed().joinToString(" ") },
                malId = o.optInt("mal_id").toString(), site = "MyAnimeList", url = o.str("url").orEmpty()
            )
        }
    }

    // ── Kitsu ──
    private suspend fun kitsu(path: String): List<MangaInfo> {
        val arr = JSONObject(Http.get("https://kitsu.io/api/edge$path", headers = mapOf("Accept" to "application/vnd.api+json"))).optJSONArray("data")
            ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val a = o.optJSONObject("attributes") ?: return@mapNotNull null
            val titles = a.optJSONObject("titles")
            val title = titles?.str("en") ?: titles?.str("en_us") ?: a.str("canonicalTitle") ?: return@mapNotNull null
            val poster = a.optJSONObject("posterImage")
            if (a.str("ageRating") == "R18" && !AdultGate.allowed) return@mapNotNull null
            MangaInfo(
                title = title, altTitles = listOfNotNull(a.str("canonicalTitle"), titles?.str("en_jp")).filter { it != title },
                cover = poster?.str("large") ?: poster?.str("original"), banner = a.optJSONObject("coverImage")?.str("large"),
                description = a.str("synopsis").orEmpty(), score = a.str("averageRating")?.toDoubleOrNull()?.div(10) ?: 0.0,
                status = mangaStatus(a.str("status")),
                format = when (a.str("subtype")) { "manhwa" -> "Manhwa"; "manhua" -> "Manhua"; "novel" -> "Novel"; "oneshot" -> "One-shot"; else -> "Manga" },
                year = a.str("startDate")?.take(4).orEmpty(), chapters = a.optInt("chapterCount"), volumes = a.optInt("volumeCount"),
                site = "Kitsu", url = "https://kitsu.io/manga/${a.str("slug") ?: o.str("id").orEmpty()}"
            )
        }
    }

    private fun mangaStatus(raw: String?): String = when (raw?.trim()?.lowercase()) {
        "publishing", "current", "releasing", "ongoing" -> "Ongoing"
        "finished", "completed" -> "Completed"
        "on hiatus", "hiatus" -> "On hiatus"
        "cancelled", "canceled", "discontinued" -> "Canceled"
        "not_yet_released", "unreleased", "upcoming", "tba", "not yet published" -> "Upcoming"
        else -> ""
    }

    private fun cleanHtml(s: String) = s.replace(Regex("(?i)<br\\s*/?>"), "\n").replace(Regex("<[^>]+>"), "").trim()
    private fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /** The hit that really is [title]: an exact (normalised) match on any of its names, else a close prefix. */
    private fun best(title: String, hits: List<MangaInfo>): MangaInfo? {
        val n = norm(title).takeIf { it.isNotEmpty() } ?: return null
        hits.firstOrNull { h -> (listOf(h.title) + h.altTitles).any { norm(it) == n } }?.let { return it }
        return hits.firstOrNull { h -> (listOf(h.title) + h.altTitles).any { val m = norm(it); m.length >= 6 && n.length >= 6 && (m.startsWith(n) || n.startsWith(m)) } }
    }

    private val cache = ConcurrentHashMap<String, MangaInfo>()
    private val missing = ConcurrentHashMap.newKeySet<String>()

    fun cached(title: String): MangaInfo? = cache[norm(title)]

    /**
     * Details for [title], from the first site that knows it: AniList, then MyAnimeList (Jikan), then Kitsu.
     * Null when nobody matches or every site is unreachable (not cached then, so it retries later).
     */
    suspend fun lookup(title: String): MangaInfo? {
        val k = norm(title)
        if (k.isEmpty()) return null
        cache[k]?.let { return it }
        if (k in missing) return null
        var reached = false
        val sites = listOf<suspend () -> List<MangaInfo>>(
            { anilist(title, "SEARCH_MATCH") },
            { jikan("/manga?q=${Http.enc(title)}&limit=10&sfw=${!AdultGate.allowed}") },
            { kitsu("/manga?filter[text]=${Http.enc(title)}&page[limit]=10") }
        )
        for (site in sites) {
            val hits = softCall { site() }
            if (hits != null) reached = true
            best(title, hits.orEmpty())?.let { cache[k] = it; return it }
        }
        if (reached) missing.add(k)
        return null
    }

    /** Discover rows. Each falls back to Jikan when AniList is down. */
    suspend fun trending(): List<MangaInfo> = softCall { anilist(null, "TRENDING_DESC") }?.takeIf { it.isNotEmpty() }
        ?: softCall { jikan("/top/manga?filter=publishing&limit=24&sfw=${!AdultGate.allowed}") }.orEmpty()

    suspend fun popular(): List<MangaInfo> = softCall { anilist(null, "POPULARITY_DESC") }?.takeIf { it.isNotEmpty() }
        ?: softCall { jikan("/top/manga?filter=bypopularity&limit=24&sfw=${!AdultGate.allowed}") }.orEmpty()

    suspend fun topRated(): List<MangaInfo> = softCall { anilist(null, "SCORE_DESC") }?.takeIf { it.isNotEmpty() }
        ?: softCall { jikan("/top/manga?limit=24&sfw=${!AdultGate.allowed}") }.orEmpty()

    suspend fun manhwa(): List<MangaInfo> = softCall { anilist(null, "POPULARITY_DESC", args = ",countryOfOrigin:KR") }.orEmpty()

    /** Search AniList, MyAnimeList and Kitsu at once; one entry per title, AniList's first. */
    suspend fun search(term: String): List<MangaInfo> = kotlinx.coroutines.coroutineScope {
        val genre = genreNames.firstOrNull { it.equals(term, true) }
        val g = async {
            if (genre == null) emptyList() else softCall { anilist(null, "POPULARITY_DESC", args = ",genre:\"$genre\"") }.orEmpty()
        }
        val a = async { softCall { anilist(term, "SEARCH_MATCH") }.orEmpty() }
        val j = async { softCall { jikan("/manga?q=${Http.enc(term)}&limit=15&sfw=${!AdultGate.allowed}") }.orEmpty() }
        val k = async { softCall { kitsu("/manga?filter[text]=${Http.enc(term)}&page[limit]=15") }.orEmpty() }
        val seen = HashSet<String>()
        (g.await() + a.await() + j.await() + k.await()).filter { seen.add(norm(it.title)) }
    }
}
