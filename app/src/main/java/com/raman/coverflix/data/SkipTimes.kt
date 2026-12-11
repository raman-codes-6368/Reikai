package com.raman.coverflix.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

enum class SkipKind(val label: String) { INTRO("Skip intro"), RECAP("Skip recap"), OUTRO("Skip outro") }

/** One skippable stretch of an episode. [endMs] = [Long.MAX_VALUE] means "runs to the end of the video". */
data class SkipSegment(val kind: SkipKind, val startMs: Long, val endMs: Long)

/**
 * Intro / recap / outro times for the episode being played.
 *  - Anime: AniSkip (by MyAnimeList id + episode). An AniList-only entry is mapped to MAL through ani.zip.
 *  - Series: TheIntroDB (TMDB or IMDb id + season / episode), then IntroDB (IMDb id) for whatever is still missing.
 * Every lookup is best effort: any failure just means no skip button.
 */
object SkipTimes {
    private val cache = ConcurrentHashMap<String, List<SkipSegment>>()
    private val malCache = ConcurrentHashMap<Int, Int>()

    suspend fun forPlayback(c: PlayCtx, durationMs: Long): List<SkipSegment> {
        val key = "${c.streamType}|${c.title.key}|${c.videoId}|${c.episode}"
        cache[key]?.let { return it }
        val found = when (c.streamType) {
            "anime" -> anime(c, durationMs)
            "series" -> series(c, durationMs)
            else -> emptyList()
        }.let { sane(it, durationMs) }
        cache[key] = found
        return found
    }

    // ── Anime ──

    private suspend fun anime(c: PlayCtx, durationMs: Long): List<SkipSegment> {
        val ep = c.episode.takeIf { it > 0 } ?: episodeFromLabel(c.label) ?: episodeFromId(c.videoId) ?: return emptyList()
        val mal = c.title.malId.toIntOrNull() ?: anilistToMal(c.title) ?: return emptyList()
        val o = JSONObject(
            Http.get(
                "https://api.aniskip.com/v2/skip-times/$mal/$ep?types=op&types=ed&types=mixed-op&types=mixed-ed&types=recap&episodeLength=0",
                timeoutMs = 8_000
            )
        )
        if (!o.optBoolean("found")) return emptyList()
        val results = o.optJSONArray("results") ?: return emptyList()
        return (0 until results.length()).mapNotNull { i ->
            val r = results.optJSONObject(i) ?: return@mapNotNull null
            val iv = r.optJSONObject("interval") ?: return@mapNotNull null
            // A timing made for a different cut of the episode (a longer / shorter release) would land in the wrong place.
            val len = (r.optDouble("episodeLength", 0.0) * 1000).toLong()
            if (len > 0 && durationMs > 0 && kotlin.math.abs(len - durationMs) > 150_000) return@mapNotNull null
            val kind = when (r.optString("skipType")) {
                "op", "mixed-op" -> SkipKind.INTRO
                "ed", "mixed-ed" -> SkipKind.OUTRO
                "recap" -> SkipKind.RECAP
                else -> return@mapNotNull null
            }
            SkipSegment(kind, (iv.optDouble("startTime", 0.0) * 1000).toLong(), (iv.optDouble("endTime", 0.0) * 1000).toLong())
        }
    }

    private suspend fun anilistToMal(t: Title): Int? {
        if (t.src != AniList.SRC) return null
        val id = t.id.toIntOrNull() ?: return null
        malCache[id]?.let { return it.takeIf { m -> m > 0 } }
        val mal = softCall {
            JSONObject(Http.get("https://api.ani.zip/mappings?anilist_id=$id", timeoutMs = 8_000))
                .optJSONObject("mappings")?.optInt("mal_id", 0)
        } ?: 0
        malCache[id] = mal
        return mal.takeIf { it > 0 }
    }

    // ── Series ──

    private suspend fun series(c: PlayCtx, durationMs: Long): List<SkipSegment> {
        val parts = c.videoId.split(':')
        val imdb = parts.firstOrNull()?.takeIf { it.startsWith("tt") }
        val season = parts.getOrNull(1)?.toIntOrNull() ?: return emptyList()
        val episode = parts.getOrNull(2)?.toIntOrNull() ?: return emptyList()
        val tmdb = c.title.id.takeIf { c.title.src.isEmpty() && c.title.kind == Kind.SERIES && it.all(Char::isDigit) }
        if (imdb == null && tmdb == null) return emptyList()

        val out = mutableListOf<SkipSegment>()
        softCall {
            val q = if (tmdb != null) "tmdb_id=$tmdb" else "imdb_id=$imdb"
            val o = JSONObject(Http.get("https://api.theintrodb.org/v2/media?$q&season=$season&episode=$episode", timeoutMs = 8_000))
            out += segments(o, "intro", SkipKind.INTRO, durationMs)
            out += segments(o, "recap", SkipKind.RECAP, durationMs)
            out += segments(o, "credits", SkipKind.OUTRO, durationMs)
        }
        if (imdb != null && SkipKind.entries.any { k -> out.none { it.kind == k } }) softCall {
            val o = JSONObject(Http.get("https://api.introdb.app/segments?imdb_id=$imdb&season=$season&episode=$episode", timeoutMs = 8_000))
            val have = out.map { it.kind }.toSet()
            if (SkipKind.INTRO !in have && !o.optBoolean("no_intro")) out += segments(o, "intro", SkipKind.INTRO, durationMs)
            if (SkipKind.RECAP !in have && !o.optBoolean("no_recap")) out += segments(o, "recap", SkipKind.RECAP, durationMs)
            if (SkipKind.OUTRO !in have && !o.optBoolean("no_outro")) out += segments(o, "outro", SkipKind.OUTRO, durationMs)
        }
        return out
    }

    /** A segment field may be one object or a list of them; times may be ms, seconds or "m:ss" strings. */
    private fun segments(o: JSONObject, field: String, kind: SkipKind, durationMs: Long): List<SkipSegment> {
        if (o.isNull(field)) return emptyList()
        val raw = o.opt(field)
        val objs = when (raw) {
            is JSONArray -> (0 until raw.length()).mapNotNull { raw.optJSONObject(it) }
            is JSONObject -> listOf(raw)
            else -> emptyList()
        }
        return objs.take(1).mapNotNull { s ->
            val start = time(s, "start") ?: if (kind == SkipKind.OUTRO) return@mapNotNull null else 0L
            val end = time(s, "end") ?: if (kind == SkipKind.OUTRO) (if (durationMs > 0) durationMs else Long.MAX_VALUE) else return@mapNotNull null
            SkipSegment(kind, start, end)
        }
    }

    private fun time(o: JSONObject, base: String): Long? {
        for (k in listOf("${base}_ms", "${base}Ms")) {
            if (o.has(k) && !o.isNull(k)) o.optDouble(k).takeIf { !it.isNaN() }?.let { return it.toLong() }
        }
        for (k in listOf("${base}_sec", "${base}Sec", "${base}_time", "${base}Time", base)) {
            if (!o.has(k) || o.isNull(k)) continue
            val secs = when (val v = o.opt(k)) {
                is Number -> v.toDouble()
                is String -> clock(v)
                else -> null
            }
            if (secs != null) return (secs * 1000).toLong()
        }
        return null
    }

    private fun clock(s: String): Double? {
        val p = s.trim().split(':')
        if (p.isEmpty() || p.size > 3) return null
        var total = 0.0
        for (x in p) total = total * 60 + (x.toDoubleOrNull() ?: return null)
        return total
    }

    // ── Shared ──

    private val EP_LABEL = Regex("""E(\d{1,4})\b""")
    private fun episodeFromLabel(label: String): Int? = EP_LABEL.findAll(label).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
    private fun episodeFromId(id: String): Int? = id.split(':').lastOrNull()?.toIntOrNull()?.takeIf { it in 1..5000 && id.contains(':') }

    /** Drops nonsense: zero or tiny stretches, intros longer than 6 min, anything covering most of the video. */
    private fun sane(list: List<SkipSegment>, durationMs: Long): List<SkipSegment> = list.mapNotNull { s ->
        val end = if (durationMs > 0) minOf(s.endMs, durationMs) else s.endMs
        val len = end - s.startMs
        when {
            s.startMs < 0 || len < 3_000 -> null
            s.kind == SkipKind.INTRO && len > 6 * 60_000 -> null
            s.kind == SkipKind.RECAP && len > 10 * 60_000 -> null
            durationMs > 0 && len > durationMs * 0.85 -> null
            durationMs > 0 && s.startMs >= durationMs -> null
            else -> s.copy(endMs = end)
        }
    }.distinctBy { it.kind to it.startMs / 1000 }.sortedBy { it.startMs }
}
