package com.raman.coverflix.data

import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

/*
 * How the anime page turns one AniList id into "a show with seasons and episodes".
 *
 * AniList has no season concept. Every cour is its own entry, and the entries of one franchise are joined by
 * PREQUEL / SEQUEL relations. So the page:
 *   1. walks that relation chain to find every entry of the franchise            (walkSeries)
 *   2. keeps the episodic ones as the "seasons" and orders them by air date        (seasonChain)
 *   3. names them "Season 2", "Season 2 Part 2", ... from what their titles say    (SeasonNaming)
 *   4. lists each season's episodes from AniList's own numbers (released count),
 *      then lays titles / stills / air dates / filler flags from other sources on top (AnimeEpisodes)
 *
 * Nothing in this file touches the network or Android, so all of it is unit-testable on a plain JVM.
 */

/** One AniList entry: a TV cour, ONA, movie, OVA... */
data class AnimeEntry(
    val id: Int,
    val malId: Int? = null,
    val english: String? = null,
    val romaji: String? = null,
    val format: String? = null,
    val status: String? = null,
    val seasonYear: Int? = null,
    val startYear: Int? = null,
    val startMonth: Int? = null,
    val startDay: Int? = null,
    val episodes: Int? = null,
    val nextEpisode: Int? = null,
    val nextAiringAt: Long? = null,
    val cover: String? = null,
    val banner: String? = null,
    val score: Int = 0,
    val isAdult: Boolean = false,
    val description: String = "",
    /** AniList's licensor rows ("Episode 5 - Title" + thumbnail); numbering is not always this entry's own. */
    val streaming: List<StreamingRow> = emptyList(),
    val relations: List<AnimeRelation> = emptyList(),
    /** True when this came from the full query (it carries its own relation list), false for a relation node. */
    val detailed: Boolean = false
) {
    val displayName: String get() = english ?: romaji ?: "Anime $id"
    val isUpcoming: Boolean get() = status == "NOT_YET_RELEASED"
    val year: Int? get() = startYear ?: seasonYear

    /** A released title AniList can neither count nor schedule: its episode list has to come from elsewhere. */
    val countUnknown: Boolean get() = !isUpcoming && episodes == null && nextEpisode == null

    /** The prequel / sequel neighbours (spin-offs, recaps and side stories are deliberately not followed). */
    val seasonNeighbours: List<AnimeEntry>
        get() = relations.filter { it.type == "PREQUEL" || it.type == "SEQUEL" }.map { it.entry }.distinctBy { it.id }

    companion object {
        /** Fields every node carries; the full query adds description, streaming rows and relations on top. */
        const val NODE_FIELDS = """
            id idMal title{romaji english} format status season seasonYear startDate{year month day} episodes
            coverImage{extraLarge large} bannerImage isAdult averageScore nextAiringEpisode{episode airingAt}
        """

        const val FULL_FIELDS = """
            $NODE_FIELDS description(asHtml:false) streamingEpisodes{title thumbnail}
            relations{edges{relationType node{ $NODE_FIELDS }}}
        """

        fun fromJson(o: JSONObject): AnimeEntry? {
            val id = o.optInt("id").takeIf { it > 0 } ?: return null
            val title = o.optJSONObject("title")
            val start = o.optJSONObject("startDate")
            val next = o.optJSONObject("nextAiringEpisode")
            val cover = o.optJSONObject("coverImage")
            val streaming = o.optJSONArray("streamingEpisodes")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val r = a.optJSONObject(i) ?: return@mapNotNull null
                    r.str("title")?.let { StreamingRow(it, r.str("thumbnail")) }
                }
            }.orEmpty()
            val relations = o.optJSONObject("relations")?.optJSONArray("edges")?.let { a ->
                (0 until a.length()).mapNotNull { i ->
                    val edge = a.optJSONObject(i) ?: return@mapNotNull null
                    val node = edge.optJSONObject("node")?.let { fromJson(it) } ?: return@mapNotNull null
                    AnimeRelation(edge.optString("relationType"), node)
                }
            }.orEmpty()
            return AnimeEntry(
                id = id,
                malId = o.positiveInt("idMal"),
                english = title?.str("english"),
                romaji = title?.str("romaji"),
                format = o.str("format"),
                status = o.str("status"),
                seasonYear = o.positiveInt("seasonYear"),
                startYear = start?.positiveInt("year"),
                startMonth = start?.positiveInt("month"),
                startDay = start?.positiveInt("day"),
                episodes = o.positiveInt("episodes"),
                nextEpisode = next?.positiveInt("episode"),
                nextAiringAt = next?.optLong("airingAt")?.takeIf { it > 0 },
                cover = cover?.str("extraLarge") ?: cover?.str("large"),
                banner = o.str("bannerImage"),
                score = o.optInt("averageScore"),
                isAdult = o.optBoolean("isAdult"),
                description = o.str("description")?.replace(Regex("<[^>]*>"), " ")?.replace(Regex("\\s+"), " ")?.trim().orEmpty(),
                streaming = streaming,
                relations = relations,
                detailed = o.has("relations")
            )
        }

        private fun JSONObject.positiveInt(key: String): Int? = if (isNull(key)) null else optInt(key).takeIf { it > 0 }
    }
}

data class AnimeRelation(val type: String, val entry: AnimeEntry)

data class StreamingRow(val title: String, val thumbnail: String?)

const val MAX_SERIES_ENTRIES = 30
const val MAX_SERIES_DEPTH = 14

/** Chronological order shared by the chain walk and the instant seed. */
val AIRING_ORDER: Comparator<AnimeEntry> = compareBy(
    { it.startYear ?: it.seasonYear ?: Int.MAX_VALUE },
    { it.startMonth ?: Int.MAX_VALUE },
    { it.startDay ?: Int.MAX_VALUE },
    { it.id }
)

/**
 * Breadth-first walk over PREQUEL / SEQUEL edges, starting from [root].
 *
 * An entry's own relations only arrive when it is fetched in full, so each level of the walk costs one batched
 * request ([fetch] takes every id of the level at once and must return only what it managed to load). The walk is
 * capped in size and depth so a sprawling franchise cannot turn into dozens of requests. Adult entries are skipped.
 */
suspend fun walkSeries(
    root: AnimeEntry,
    hideAdult: Boolean = !AdultGate.allowed,
    fetch: suspend (List<Int>) -> List<AnimeEntry>
): List<AnimeEntry> {
    val found = LinkedHashMap<Int, AnimeEntry>().apply { put(root.id, root) }
    val expanded = HashSet<Int>()
    var frontier: List<AnimeEntry> = listOf(root)
    var depth = 0
    while (frontier.isNotEmpty() && depth < MAX_SERIES_DEPTH) {
        val level = frontier.filter { expanded.add(it.id) }
        if (level.isEmpty()) break
        val full = HashMap<Int, AnimeEntry>()
        level.filter { it.detailed }.forEach { full[it.id] = it }
        val missing = level.filter { !it.detailed }.map { it.id }
        if (missing.isNotEmpty()) fetch(missing).forEach { full[it.id] = it }

        val next = LinkedHashMap<Int, AnimeEntry>()
        for (lite in level) {
            val entry = full[lite.id] ?: lite
            found[entry.id] = entry
            for (n in entry.seasonNeighbours) {
                if (hideAdult && n.isAdult) continue
                if (n.id !in found) {
                    if (found.size >= MAX_SERIES_ENTRIES) continue
                    found[n.id] = n
                }
                if (n.id !in expanded) next[n.id] = found.getValue(n.id)
            }
        }
        frontier = next.values.toList()
        depth++
    }
    return found.values.sortedWith(AIRING_ORDER)
}

private val EPISODIC_FORMATS = setOf("TV", "TV_SHORT", "ONA")

private fun isFinalSeason(e: AnimeEntry) =
    listOfNotNull(e.english, e.romaji).any { it.contains("final season", true) }

/** Episodic formats, plus a final season that ends in specials (Attack on Titan's THE FINAL CHAPTERS). */
private fun isSeason(e: AnimeEntry) =
    e.format in EPISODIC_FORMATS || (e.format == "SPECIAL" && isFinalSeason(e))

/**
 * The entries that count as numbered seasons, in air order: episodic formats, plus the page's own entry.
 * A page opened on a movie / OVA / special has no season picker of its own (it would be mislabelled "Season 2");
 * its franchise shows up in [seasonExtras] instead.
 */
fun seasonChain(root: AnimeEntry, series: List<AnimeEntry>): List<AnimeEntry> =
    if (root.format != null && !isSeason(root)) listOf(root)
    else series.filter { it.id == root.id || isSeason(it) }.distinctBy { it.id }.sortedWith(AIRING_ORDER)

/** Everything else in the franchise: films, OVAs, specials (and the seasons, when the page is a film). */
fun seasonExtras(chain: List<AnimeEntry>, series: List<AnimeEntry>): List<AnimeEntry> {
    val ids = chain.mapTo(HashSet()) { it.id }
    return series.filter { it.id !in ids }.sortedWith(AIRING_ORDER)
}

/**
 * What to call each entry of the season picker: "Season 2", "Season 2 Part 2", or - when every entry is one season
 * split into parts - "Part 3".
 *
 * Counting entries would call the second half of season 2 "Season 3", so the numbers come from the titles:
 * "Season 3" / "3rd Season" name a season outright; "Part 2" / "Cour 2" on an entry that names none belongs to the
 * season before it - unless that leaves a numbered season with a gap before it, in which case the "part" was really
 * a season. Entries sharing a season are told apart as Part 1, Part 2, ... in air order.
 */
object SeasonNaming {
    private val SEASON_N = Regex("""\bseason\s*(\d{1,2})\b""", RegexOption.IGNORE_CASE)
    private val NTH_SEASON = Regex("""\b(\d{1,2})(?:st|nd|rd|th)\s+season\b""", RegexOption.IGNORE_CASE)
    private val PART_N = Regex("""\bpart\s*(\d{1,2}|iv|iii|ii|i)\b""", RegexOption.IGNORE_CASE)
    private val COUR_N = Regex("""\bcour\s*(\d{1,2})\b""", RegexOption.IGNORE_CASE)
    private val NTH_COUR = Regex("""\b(\d{1,2})(?:st|nd|rd|th)\s+cour\b""", RegexOption.IGNORE_CASE)
    private val ROMAN = mapOf("i" to 1, "ii" to 2, "iii" to 3, "iv" to 4)

    private fun names(e: AnimeEntry) = listOfNotNull(e.english, e.romaji)

    /** The season number an entry's title states outright, or null. */
    fun explicitSeason(e: AnimeEntry): Int? = names(e).firstNotNullOfOrNull { n ->
        SEASON_N.find(n)?.groupValues?.get(1)?.toIntOrNull() ?: NTH_SEASON.find(n)?.groupValues?.get(1)?.toIntOrNull()
    }

    /** The part / cour number an entry's title states, or null. */
    fun partNumber(e: AnimeEntry): Int? = names(e).firstNotNullOfOrNull { n ->
        PART_N.find(n)?.groupValues?.get(1)?.let { it.toIntOrNull() ?: ROMAN[it.lowercase()] }
            ?: COUR_N.find(n)?.groupValues?.get(1)?.toIntOrNull()
            ?: NTH_COUR.find(n)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun assign(chain: List<AnimeEntry>, partsJoinPrevious: Boolean): List<Int> {
        var previous = 0
        var previousFinal = false
        return chain.map { e ->
            val part = partNumber(e)
            val joins = partsJoinPrevious && part != null && part >= 2 && previous > 0
            // Every later "Final Season ..." entry is another part of that same season.
            val sameFinal = previousFinal && isFinalSeason(e)
            val season = explicitSeason(e) ?: if (joins || sameFinal) previous else previous + 1
            previousFinal = isFinalSeason(e)
            previous = season
            season
        }
    }

    fun seasonNumbers(chain: List<AnimeEntry>): List<Int> {
        val joined = assign(chain, partsJoinPrevious = true)
        val contiguous = joined.distinct().sorted().zipWithNext().all { (a, b) -> b == a + 1 }
        return if (contiguous) joined else assign(chain, partsJoinPrevious = false)
    }

    /** Picker label by AniList id. */
    fun labels(chain: List<AnimeEntry>): Map<Int, String> {
        if (chain.isEmpty()) return emptyMap()
        val numbers = seasonNumbers(chain)
        val sizes = numbers.groupingBy { it }.eachCount()
        val oneSeasonInParts = sizes.size == 1 && chain.size > 1
        val seen = HashMap<Int, Int>()
        return chain.indices.associate { i ->
            val season = numbers[i]
            val part = (seen[season] ?: 0) + 1
            seen[season] = part
            chain[i].id to when {
                oneSeasonInParts -> "Part $part"
                (sizes[season] ?: 1) > 1 -> "Season $season Part $part"
                else -> "Season $season"
            }
        }
    }
}

/** One row of a season's episode list. [videoId] is what the stream sources are asked for. */
data class AnimeEp(
    val number: Int,
    val videoId: String,
    val title: String? = null,
    val still: String? = null,
    /** yyyy-MM-dd */
    val airDate: String? = null,
    val filler: Boolean = false,
    val recap: Boolean = false,
    val unaired: Boolean = false
)

/** What one catalogue knows about one episode; any field may be missing. */
data class EpisodeInfo(
    val number: Int,
    val title: String? = null,
    val still: String? = null,
    val airDate: String? = null,
    val filler: Boolean = false,
    val recap: Boolean = false,
    val videoId: String? = null
)

object AnimeEpisodes {
    /** Japanese broadcast days: catalogue air dates are days in Japan, not on the device. */
    private val BROADCAST_ZONE: ZoneId = ZoneId.of("Asia/Tokyo")
    private const val MAX_EPISODES = 2000

    /** The id stream sources are asked for when no addon supplied its own (e.g. a Kitsu id). */
    fun videoId(e: AnimeEntry, number: Int): String =
        if (e.malId != null) "mal:${e.malId}:$number" else "anilist:${e.id}:$number"

    /**
     * How many episodes of [e] are out: the total for a finished run, or the one before AniList's next scheduled
     * episode for a running one. An announced entry often carries its planned count and none of it has aired.
     */
    fun releasedCount(e: AnimeEntry): Int {
        if (e.isUpcoming) return 0
        val beforeNext = e.nextEpisode?.minus(1)?.coerceAtLeast(0)
        val total = e.episodes
        return when {
            beforeNext != null && total != null -> minOf(beforeNext, total)
            beforeNext != null -> beforeNext
            else -> total ?: 0
        }.coerceIn(0, MAX_EPISODES)
    }

    /** Episode numbers only - what the page can show before any other source has answered. */
    fun skeleton(e: AnimeEntry): List<AnimeEp> =
        (1..releasedCount(e)).map { AnimeEp(it, videoId(e, it)) }

    /** AniList's licensor rows as episode info, or nothing when their numbering is not this entry's own. */
    fun fromStreaming(e: AnimeEntry): List<EpisodeInfo> {
        val rows = e.streaming.mapNotNull { r ->
            val m = STREAM_TITLE.matchEntire(r.title) ?: return@mapNotNull null
            val n = m.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            EpisodeInfo(n, title = m.groupValues[2].trim().takeIf { it.isNotEmpty() }, still = r.thumbnail)
        }.distinctBy { it.number }
        if (rows.isEmpty()) return emptyList()
        // A licensor numbers whatever run it streams: for a later cour that is 13..24, which is not this entry.
        val limit = maxOf(e.episodes ?: 0, releasedCount(e))
        if (limit > 0 && rows.all { it.number <= limit } || limit == 0 && rows.minOf { it.number } <= 1) return rows
        // A later cour numbered 13..24: shift to 1..12, but only when it is exactly this entry's full run.
        val first = rows.minOf { it.number }
        val wholeRun = rows.size == limit && rows.maxOf { it.number } - first + 1 == limit
        return if (wholeRun) rows.map { it.copy(number = it.number - first + 1) } else emptyList()
    }

    private val STREAM_TITLE = Regex("""^\s*(?:episode|ep\.?|e)\s*(\d{1,4})\s*[-–—:.]?\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val GENERIC_TITLE = Regex("""^(?:episode|ep\.?)\s*\d+$""", RegexOption.IGNORE_CASE)

    /** "Episode 5" says nothing a number badge does not: only real names count as titles. */
    fun meaningfulTitle(t: String?): String? = t?.trim()?.takeIf { it.isNotEmpty() && !GENERIC_TITLE.matches(it) }

    /** One Jikan `/anime/{id}/episodes` page: its rows, and whether another page follows. */
    fun parseJikanPage(root: JSONObject): Pair<List<EpisodeInfo>, Boolean> {
        val data = root.optJSONArray("data")
        val rows = if (data == null) emptyList() else (0 until data.length()).mapNotNull { i ->
            val o = data.optJSONObject(i) ?: return@mapNotNull null
            val n = o.optInt("mal_id").takeIf { it > 0 } ?: return@mapNotNull null // for this endpoint mal_id IS the episode number
            EpisodeInfo(
                n, title = o.str("title"), airDate = o.str("aired")?.take(10),
                filler = o.optBoolean("filler"), recap = o.optBoolean("recap")
            )
        }
        return rows to (root.optJSONObject("pagination")?.optBoolean("has_next_page") == true)
    }

    /**
     * An episode is unaired only when a source positively says so: AniList's schedule (the next episode and
     * everything after it), or a catalogue air date later than today in Japan. Never merely because nothing placed it.
     */
    fun isUnaired(e: AnimeEntry, number: Int, airDate: String?, today: LocalDate): Boolean {
        if (e.isUpcoming) return true
        if (e.status == "FINISHED") return false
        e.nextEpisode?.let { return number >= it }
        val day = airDate?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
        return day.isAfter(today)
    }

    /**
     * The final rows of a season: AniList's episode numbers, with every other catalogue laid over them. [layers] are
     * in priority order - the first layer that knows a field wins it, which is how a stream addon's own ids end up on
     * the rows while Jikan still supplies the filler flags.
     */
    fun compose(
        e: AnimeEntry,
        layers: List<List<EpisodeInfo>>,
        today: LocalDate = LocalDate.now(BROADCAST_ZONE)
    ): List<AnimeEp> {
        val byLayer = layers.map { layer -> layer.groupBy { it.number }.mapValues { it.value.first() } }
        val base = skeleton(e)
        // An entry AniList cannot count (an OVA series, say) is counted from whatever the catalogues list.
        val numbers = if (base.isNotEmpty() || !e.countUnknown) base.map { it.number }
        else byLayer.flatMap { it.keys }.filter { it in 1..MAX_EPISODES }.distinct().sorted()
        return numbers.map { n ->
            val infos = byLayer.mapNotNull { it[n] }
            val air = infos.firstNotNullOfOrNull { it.airDate?.takeIf { d -> d.length >= 10 } }?.take(10)
            AnimeEp(
                number = n,
                videoId = infos.firstNotNullOfOrNull { it.videoId?.takeIf { v -> v.isNotBlank() } } ?: videoId(e, n),
                title = infos.firstNotNullOfOrNull { meaningfulTitle(it.title) },
                still = infos.firstNotNullOfOrNull { it.still?.takeIf { s -> s.isNotBlank() } },
                airDate = air,
                filler = infos.any { it.filler },
                recap = infos.any { it.recap },
                unaired = isUnaired(e, n, air, today)
            )
        }
    }
}
