package com.raman.coverflix.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Anime catalogs from AniList (public GraphQL API, no key). Fresher than MAL-based lists and supports airing info. */
object AniList {
    const val SRC = "anilist"
    internal const val URL = "https://graphql.anilist.co"

    private const val FIELDS = """
        id idMal title{romaji english} coverImage{extraLarge large} bannerImage description(asHtml:false)
        averageScore episodes format status startDate{year month day} nextAiringEpisode{episode airingAt} genres
    """

    /** Light field set for big user lists (no description / genres). */
    internal const val LITE = """
        id idMal title{romaji english} coverImage{extraLarge large} bannerImage
        averageScore episodes format status startDate{year month day} nextAiringEpisode{episode airingAt}
    """

    private val LIST_Q get() = """
        query(${'$'}page:Int,${'$'}sort:[MediaSort],${'$'}season:MediaSeason,${'$'}year:Int,${'$'}format:MediaFormat,
              ${'$'}status:MediaStatus,${'$'}search:String,${'$'}genre:String,${'$'}tags:[String],${'$'}genres:[String]){
          Page(page:${'$'}page,perPage:24){
            media(type:ANIME,${AdultGate.anilistArg}sort:${'$'}sort,season:${'$'}season,seasonYear:${'$'}year,format:${'$'}format,
                  status:${'$'}status,search:${'$'}search,genre:${'$'}genre,tag_in:${'$'}tags,genre_in:${'$'}genres){ $FIELDS }
          }
        }
    """

    /** WINTER / SPRING / SUMMER / FALL for today, shifted by [offset] seasons. */
    fun season(offset: Int = 0): Pair<String, Int> {
        val names = listOf("WINTER", "SPRING", "SUMMER", "FALL")
        val now = LocalDate.now()
        val idx = (now.monthValue - 1) / 3 + offset
        val year = now.year + Math.floorDiv(idx, 4)
        return names[Math.floorMod(idx, 4)] to year
    }

    suspend fun browse(
        sort: String? = null, season: String? = null, year: Int? = null, format: String? = null,
        status: String? = null, search: String? = null, genre: String? = null, page: Int = 1,
        tags: List<String>? = null, genres: List<String>? = null
    ): List<Title> {
        val vars = JSONObject().put("page", page)
        if (sort != null) vars.put("sort", JSONArray().put(sort))
        if (season != null) vars.put("season", season)
        if (year != null) vars.put("year", year)
        if (format != null) vars.put("format", format)
        if (status != null) vars.put("status", status)
        if (search != null) vars.put("search", search)
        if (genre != null) vars.put("genre", genre)
        if (!tags.isNullOrEmpty()) vars.put("tags", JSONArray(tags))
        if (!genres.isNullOrEmpty()) vars.put("genres", JSONArray(genres))
        val body = JSONObject().put("query", LIST_Q).put("variables", vars).toString()
        val arr = JSONObject(Http.postJson(URL, body)).optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media")
            ?: return emptyList()
        return (0 until arr.length()).mapNotNull { parse(arr.getJSONObject(it)) }.distinctBy { it.id }
    }

    suspend fun search(q: String): List<Title> = browse(sort = "SEARCH_MATCH", search = q)

    /** One episode going on air: [title] is the show, [episode] the number, [airingAt] epoch seconds. */
    data class Airing(val title: Title, val episode: Int, val airingAt: Long)

    private val SCHEDULE_Q = """
        query(${'$'}from:Int,${'$'}to:Int,${'$'}page:Int){
          Page(page:${'$'}page,perPage:50){
            pageInfo{hasNextPage}
            airingSchedules(airingAt_greater:${'$'}from,airingAt_lesser:${'$'}to,sort:TIME){
              episode airingAt media{ $LITE isAdult }
            }
          }
        }
    """

    /** Every episode airing between [fromSec] and [toSec] (epoch seconds), soonest first. */
    suspend fun schedule(fromSec: Long, toSec: Long): List<Airing> {
        val out = ArrayList<Airing>()
        var page = 1
        while (page <= 8) {
            val vars = JSONObject().put("from", fromSec).put("to", toSec).put("page", page)
            val body = JSONObject().put("query", SCHEDULE_Q).put("variables", vars).toString()
            val pg = JSONObject(Http.postJson(URL, body)).optJSONObject("data")?.optJSONObject("Page") ?: break
            val arr = pg.optJSONArray("airingSchedules")
            if (arr != null) for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val media = o.optJSONObject("media") ?: continue
                if (media.optBoolean("isAdult")) continue
                val t = parse(media) ?: continue
                out.add(Airing(t, o.optInt("episode"), o.optLong("airingAt")))
            }
            if (pg.optJSONObject("pageInfo")?.optBoolean("hasNextPage") != true) break
            page++
        }
        return out.sortedBy { it.airingAt }
    }

    private fun formatLabel(f: String?) = when (f) {
        "TV" -> "TV"; "TV_SHORT" -> "Short"; "MOVIE" -> "Movie"; "OVA" -> "OVA"; "ONA" -> "ONA"
        "SPECIAL" -> "Special"; "MUSIC" -> "Music"; else -> ""
    }

    internal fun parse(o: JSONObject): Title? {
        val t = o.optJSONObject("title")
        val name = t?.str("english") ?: t?.str("romaji") ?: return null
        val cover = o.optJSONObject("coverImage")?.let { it.str("extraLarge") ?: it.str("large") }
        val sd = o.optJSONObject("startDate")
        val y = sd?.optInt("year") ?: 0
        val released = if (y > 0) "%04d-%02d-%02d".format(y, (sd?.optInt("month") ?: 1).coerceAtLeast(1), (sd?.optInt("day") ?: 1).coerceAtLeast(1)) else ""
        val eps = o.optInt("episodes").takeIf { it > 0 }?.let { "$it eps" }
        val next = o.optJSONObject("nextAiringEpisode")?.let {
            val at = Instant.ofEpochSecond(it.optLong("airingAt")).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("EEE d MMM"))
            "Ep ${it.optInt("episode")} • $at"
        }
        return Title(
            id = o.getInt("id").toString(),
            kind = Kind.ANIME,
            name = name,
            overview = o.str("description")?.replace(Regex("<[^>]*>"), " ")?.replace(Regex("\\s+"), " ")?.trim() ?: "",
            poster = cover,
            backdrop = o.str("bannerImage") ?: cover,
            year = if (y > 0) y.toString() else "",
            rating = o.optInt("averageScore") / 10.0,
            extra = listOfNotNull(formatLabel(o.str("format")).ifBlank { null }, eps, next).joinToString(" • "),
            src = SRC,
            status = statusLabel(o.str("status")),
            released = released,
            malId = o.optInt("idMal").takeIf { it > 0 }?.toString() ?: "",
            episodes = o.optInt("episodes")
        )
    }

    /** One tappable image in the profile pickers (character portrait, anime banner or anime cover). */
    data class ImagePick(val url: String, val label: String, val sub: String = "")

    enum class PickKind { CHARACTER, BANNER, COVER }

    /**
     * Art for profile customisation, straight from AniList: character portraits for avatars, wide banners for the
     * profile header, posters for the pinned covers. Empty [q] returns the most popular first.
     */
    suspend fun pickImages(kind: PickKind, q: String, page: Int = 1): List<ImagePick> {
        val vars = JSONObject().put("page", page)
        if (q.isNotBlank()) vars.put("q", q.trim())
        if (kind == PickKind.CHARACTER) {
            val query = """
                query(${'$'}page:Int,${'$'}q:String){ Page(page:${'$'}page,perPage:30){
                  characters(search:${'$'}q,sort:FAVOURITES_DESC){
                    id name{userPreferred} image{large}
                    media(perPage:1,sort:POPULARITY_DESC){nodes{title{romaji english}}}
                  } } }
            """
            val body = JSONObject().put("query", query).put("variables", vars).toString()
            val arr = JSONObject(Http.postJson(URL, body)).optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("characters")
                ?: return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val c = arr.optJSONObject(i) ?: return@mapNotNull null
                val img = c.optJSONObject("image")?.str("large") ?: return@mapNotNull null
                if (img.contains("default.png")) return@mapNotNull null
                val from = c.optJSONObject("media")?.optJSONArray("nodes")?.optJSONObject(0)?.optJSONObject("title")
                ImagePick(img, c.optJSONObject("name")?.str("userPreferred") ?: "", from?.str("english") ?: from?.str("romaji") ?: "")
            }
        }
        vars.put("sort", JSONArray().put(if (q.isBlank()) "POPULARITY_DESC" else "SEARCH_MATCH"))
        val query = """
            query(${'$'}page:Int,${'$'}q:String,${'$'}sort:[MediaSort]){ Page(page:${'$'}page,perPage:${if (kind == PickKind.BANNER) 50 else 30}){
              media(type:ANIME,${AdultGate.anilistArg}search:${'$'}q,sort:${'$'}sort){ id title{romaji english} coverImage{extraLarge large} bannerImage }
            } }
        """
        val body = JSONObject().put("query", query).put("variables", vars).toString()
        val arr = JSONObject(Http.postJson(URL, body)).optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media")
            ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val m = arr.optJSONObject(i) ?: return@mapNotNull null
            val t = m.optJSONObject("title")
            val name = t?.str("english") ?: t?.str("romaji") ?: ""
            val img = if (kind == PickKind.BANNER) m.str("bannerImage")
            else m.optJSONObject("coverImage")?.let { it.str("extraLarge") ?: it.str("large") }
            img?.let { ImagePick(it, name) }
        }
    }

    /** Looked up by AniList [id], or by MyAnimeList id when [byMal] is true. */
    suspend fun detail(id: String, byMal: Boolean = false): Detail {
        val q = """
            query(${'$'}id:Int){ Media(${if (byMal) "idMal" else "id"}:${'$'}id,type:ANIME){
              $FIELDS duration trailer{id site} season seasonYear source countryOfOrigin title{native} studios(isMain:true){nodes{name}} endDate{year month day} externalLinks{site url type}
              relations{edges{relationType node{ type $FIELDS }}}
              recommendations(perPage:12,sort:RATING_DESC){nodes{mediaRecommendation{ $FIELDS }}}
            } }
        """
        val body = JSONObject().put("query", q).put("variables", JSONObject().put("id", id.toInt())).toString()
        val m = JSONObject(Http.postJson(URL, body)).optJSONObject("data")?.optJSONObject("Media") ?: return Detail()
        val genres = m.optJSONArray("genres")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
        val trailer = m.optJSONObject("trailer")?.takeIf { it.optString("site") == "youtube" }
            ?.str("id")?.let { "https://www.youtube.com/watch?v=$it" }
        val providers = m.optJSONArray("externalLinks")?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }
                .filter { it.optString("type") == "STREAMING" }
                .mapNotNull { l -> l.str("site")?.let { Provider(it, l.str("url")) } }
        } ?: emptyList()
        val mal = m.optInt("idMal").takeIf { it > 0 }?.let { Provider("MyAnimeList", "https://myanimelist.net/anime/$it") }
        val similar = m.optJSONObject("recommendations")?.optJSONArray("nodes")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optJSONObject("mediaRecommendation")?.let(::parse) }
        } ?: emptyList()
        val relations = m.optJSONObject("relations")?.optJSONArray("edges")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val edge = a.optJSONObject(i) ?: return@mapNotNull null
                val node = edge.optJSONObject("node")?.takeIf { it.optString("type") == "ANIME" } ?: return@mapNotNull null
                val label = edge.optString("relationType").replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
                parse(node)?.let { label to it }
            }.distinctBy { it.second.id }
        }.orEmpty()
        val sd = m.optJSONObject("startDate")
        val started = sd?.optInt("year")?.takeIf { it > 0 }?.let { "%04d-%02d-%02d".format(it, sd.optInt("month").coerceAtLeast(1), sd.optInt("day").coerceAtLeast(1)) }
        val studios = m.optJSONObject("studios")?.optJSONArray("nodes")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.str("name") } }.orEmpty()
        fun pretty(s: String?) = s?.replace('_', ' ')?.lowercase()?.replaceFirstChar { it.uppercase() }
        val info = listOfNotNull(
            m.optJSONObject("title")?.str("native")?.let { "Japanese title" to it },
            formatLabel(m.str("format")).ifBlank { null }?.let { "Format" to it },
            statusLabel(m.str("status")).ifBlank { null }?.let { "Status" to it },
            m.optInt("episodes").takeIf { it > 0 }?.let { "Episodes" to "$it" },
            m.optInt("duration").takeIf { it > 0 }?.let { "Episode length" to "$it min" },
            started?.let { "Started" to it },
            m.optJSONObject("endDate")?.optInt("year")?.takeIf { it > 0 }?.let { "Ended" to it.toString() },
            pretty(m.str("season"))?.let { "Season" to "$it ${m.optInt("seasonYear").takeIf { y -> y > 0 } ?: ""}".trim() },
            studios.takeIf { it.isNotEmpty() }?.let { "Studio" to it.joinToString(", ") },
            pretty(m.str("source"))?.let { "Source" to it },
            m.str("countryOfOrigin")?.let { "Country" to it },
            m.optInt("idMal").takeIf { it > 0 }?.let { "MyAnimeList" to "#$it" },
            "AniList" to "#${m.optInt("id")}"
        )
        return Detail(
            genres = genres, trailerUrl = trailer,
            providers = (providers + listOfNotNull(mal, Provider("AniList", "https://anilist.co/anime/${m.optInt("id")}"))).distinctBy { it.name },
            runtime = m.optInt("duration").takeIf { it > 0 }?.let { "$it min/ep" } ?: "",
            status = statusLabel(m.str("status")), similar = similar,
            videos = listOfNotNull(m.optJSONObject("trailer")?.takeIf { it.optString("site") == "youtube" }?.str("id")?.let { Video("Official trailer", it) }),
            info = info, relations = relations
        )
    }
}
