package com.raman.coverflix.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.raman.coverflix.BuildConfig
import com.raman.coverflix.cs.CsResolver
import org.json.JSONObject
import java.io.File
import java.util.Locale

/** One online-subtitle search hit (one downloadable subtitle file). */
data class OsSubtitle(
    val fileId: Long,
    val language: String,
    val release: String,
    val fileName: String,
    val downloads: Int,
    val rating: Double,
    val hearingImpaired: Boolean,
    val trusted: Boolean,
    val machineMade: Boolean,
    val fps: Double
) {
    val title: String get() = release.ifBlank { fileName }.ifBlank { "Subtitle $fileId" }
}

/** What to look for. [imdbId] is the "tt…" id of the film, or of the series when [episode] is set. */
data class OsQuery(
    val imdbId: String?, val title: String, val year: Int?, val season: Int?, val episode: Int?, val isEpisode: Boolean
)

/**
 * Online subtitles, served by the OpenSubtitles.com REST API v1 (https://api.opensubtitles.com/api/v1): search,
 * download and keep subtitles on disk. No account is needed: the app carries several API keys and moves on to the
 * next one when a key is rejected or has used up its quota ([withKey]). Downloaded files are kept in the app's
 * private storage and handed to the player as file:// subtitle tracks.
 */
object OpenSubtitles {
    private const val PREFS = "coverflix_opensubs"
    private const val HOST = "api.opensubtitles.com"
    private val USER_AGENT = "Reikai v${BuildConfig.VERSION_NAME}"

    private var sp: SharedPreferences? = null
    private lateinit var app: Context

    /** Language codes the search asks for, most wanted first (ISO 639-1, "pt-br" and "zh-cn" style variants). */
    var languages by mutableStateOf(listOf("en"))
        private set
    var includeHearingImpaired by mutableStateOf(true)
        private set

    @Synchronized
    fun init(context: Context) {
        if (sp != null) return
        app = context.applicationContext
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { sp = it }
        // Sign-in was removed: forget anything an older version saved.
        p.edit().remove("key").remove("user").remove("pass").remove("token").remove("token_exp").remove("base").apply()
        languages = p.getString("langs", "en").orEmpty().split(',').map { it.trim().lowercase() }.filter { it.isNotBlank() }.ifEmpty { listOf("en") }
        includeHearingImpaired = p.getBoolean("hi", true)
        offlineAuto = p.getBoolean("offline", true)
    }

    val configured: Boolean get() = keys.isNotEmpty()

    // ───── API keys ─────

    /** Every key the app may use, in order: a key from the build first (if any), then the built-in ones. */
    private val keys: List<String> by lazy {
        (listOf(BuildConfig.OPENSUBTITLES_API_KEY) + OpenSubtitlesKeys.ALL).map { it.trim() }.filter { it.isNotBlank() }.distinct()
    }

    /** Index of the key that last worked; the next request starts with it. */
    @Volatile private var lastGood = 0

    private fun restKey(op: String, key: String) = "rest_${op}_${key.takeLast(8)}"
    private fun restUntil(op: String, key: String): Long = sp?.getLong(restKey(op, key), 0L) ?: 0L
    private fun rest(op: String, key: String, ms: Long) {
        sp?.edit()?.putLong(restKey(op, key), System.currentTimeMillis() + ms)?.apply()
    }

    /**
     * Runs [call] with an API key. A key that is rejected (401 / 403), out of daily downloads (406) or rate-limited
     * (429) is put aside for a while and the next key is tried, one after another, until one answers. Any other
     * error (no network, server trouble, a bad request) is reported straight away: another key would not help.
     * [op] keeps search and download limits apart, since a key can be out of downloads and still search fine.
     */
    private suspend fun <T> withKey(op: String, call: suspend (String) -> T): T {
        val all = keys
        if (all.isEmpty()) throw IllegalStateException("Online subtitles aren’t available right now")
        val start = lastGood.coerceIn(0, all.lastIndex)
        val ordered = all.indices.map { all[(start + it) % all.size] }
        val now = System.currentTimeMillis()
        // When every key is resting, try them anyway instead of failing outright.
        val order = ordered.filter { restUntil(op, it) <= now }.ifEmpty { ordered }
        var last: HttpException? = null
        for (key in order) {
            try {
                val result = call(key)
                lastGood = all.indexOf(key)
                return result
            } catch (e: HttpException) {
                when (e.code) {
                    401, 403 -> rest(op, key, 6 * 3_600_000L)
                    406 -> rest(op, key, 12 * 3_600_000L)
                    429 -> rest(op, key, 2 * 60_000L)
                    else -> throw IllegalStateException(friendly(e))
                }
                last = e
            }
        }
        throw IllegalStateException(last?.let { friendly(it) } ?: "Online subtitles aren’t available right now")
    }

    fun updateLanguages(v: List<String>) {
        languages = v.map { it.lowercase() }.distinct().ifEmpty { listOf("en") }
        sp?.edit()?.putString("langs", languages.joinToString(","))?.apply()
    }

    fun toggleLanguage(code: String) {
        val c = code.lowercase()
        updateLanguages(if (c in languages) languages - c else languages + c)
    }

    fun updateIncludeHearingImpaired(v: Boolean) {
        includeHearingImpaired = v
        sp?.edit()?.putBoolean("hi", v)?.apply()
    }

    /** Languages offered as quick chips in the player; anything the viewer already picked is added to the list. */
    val commonLanguages: List<String> = listOf(
        "en", "es", "fr", "de", "pt-br", "pt-pt", "it", "ar", "hi", "ru", "ja", "ko", "zh-cn", "zh-tw", "tr", "id", "vi", "th", "nl", "pl"
    )

    fun languageName(code: String): String {
        val tag = code.lowercase()
        val loc = Locale.forLanguageTag(tag)
        val base = loc.getDisplayLanguage(Locale.ENGLISH).takeIf { it.isNotBlank() } ?: return tag.uppercase()
        return when (tag) {
            "pt-br" -> "Portuguese (Brazil)"
            "pt-pt" -> "Portuguese (Portugal)"
            "zh-cn" -> "Chinese (Simplified)"
            "zh-tw" -> "Chinese (Traditional)"
            else -> base
        }
    }

    /** Builds the search for what is being played. */
    fun queryFor(ctx: PlayCtx): OsQuery {
        val vid = ctx.videoId
        val imdb = vid.substringBefore(':').takeIf { it.startsWith("tt") } ?: ctx.title.id.takeIf { it.startsWith("tt") }
        val se = CsResolver.seasonEpisodeOf(vid)
        val series = ctx.title.kind == Kind.SERIES || ctx.title.kind == Kind.ANIME || ctx.streamType == "series" ||
            ctx.streamType == "anime" || se != null
        val episode = se?.second ?: ctx.episode.takeIf { it > 0 }
        // Without an IMDb id (anime ids) the title is searched by name, where a season number would only narrow it wrongly.
        val season = if (imdb != null) se?.first else null
        return OsQuery(
            imdbId = imdb, title = ctx.title.name, year = ctx.title.year.take(4).toIntOrNull(),
            season = season, episode = if (series) episode else null, isEpisode = series && episode != null
        )
    }

    private fun base(): String = "https://$HOST/api/v1"

    private fun headers(key: String): Map<String, String> =
        linkedMapOf("Api-Key" to key, "User-Agent" to USER_AGENT, "Accept" to "application/json")

    /** Searches online subtitles. Results are ordered by what most viewers downloaded, trusted uploaders first. */
    suspend fun search(q: OsQuery, languages: List<String> = this.languages): List<OsSubtitle> {
        require(configured) { "Online subtitles aren’t available right now" }
        val p = sortedMapOf<String, String>()
        if (q.isEpisode) {
            if (q.imdbId != null) p["parent_imdb_id"] = q.imdbId.removePrefix("tt").trimStart('0') else p["query"] = q.title
            q.season?.let { p["season_number"] = it.toString() }
            q.episode?.let { p["episode_number"] = it.toString() }
            p["type"] = "episode"
        } else {
            if (q.imdbId != null) p["imdb_id"] = q.imdbId.removePrefix("tt").trimStart('0')
            else { p["query"] = q.title; q.year?.let { p["year"] = it.toString() } }
            p["type"] = "movie"
        }
        p["languages"] = languages.joinToString(",").lowercase()
        if (!includeHearingImpaired) p["hearing_impaired"] = "exclude"
        val qs = p.entries.joinToString("&") { "${it.key}=${Http.enc(it.value)}" }
        val body = withKey("search") { key -> Http.get("${base()}/subtitles?$qs", 20_000, headers(key)) }
        val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
        val out = ArrayList<OsSubtitle>()
        for (i in 0 until data.length()) {
            val a = data.optJSONObject(i)?.optJSONObject("attributes") ?: continue
            val file = a.optJSONArray("files")?.optJSONObject(0) ?: continue
            val fid = file.optLong("file_id", 0L).takeIf { it > 0 } ?: continue
            out.add(
                OsSubtitle(
                    fileId = fid,
                    language = a.optString("language").ifBlank { "und" },
                    release = a.optString("release").takeIf { it != "null" }.orEmpty(),
                    fileName = file.optString("file_name").takeIf { it != "null" }.orEmpty(),
                    downloads = a.optInt("download_count"),
                    rating = a.optDouble("ratings", 0.0),
                    hearingImpaired = a.optBoolean("hearing_impaired"),
                    trusted = a.optBoolean("from_trusted"),
                    machineMade = a.optBoolean("ai_translated") || a.optBoolean("machine_translated"),
                    fps = a.optDouble("fps", 0.0)
                )
            )
        }
        val order = languages.map { it.lowercase() }
        return out.distinctBy { it.fileId }.sortedWith(
            compareBy<OsSubtitle> { s -> order.indexOf(s.language.lowercase()).let { if (it < 0) order.size else it } }
                .thenBy { it.machineMade }
                .thenByDescending { it.trusted }
                .thenByDescending { it.downloads }
        )
    }

    var offlineAuto by mutableStateOf(true)
        private set

    fun updateOfflineAuto(v: Boolean) {
        offlineAuto = v
        sp?.edit()?.putBoolean("offline", v)?.apply()
    }

    /**
     * For "save for offline": the most downloaded non-machine subtitle in the viewer's first language, unless the stream
     * already brought one in that language. Null on any problem (it never blocks the download).
     */
    suspend fun bestForOffline(play: PlayCtx): SubtitleTrack? {
        if (!offlineAuto || !configured) return null
        val lang = languages.first()
        if (play.subtitles.any { it.lang.equals(lang.substringBefore('-'), true) }) return null
        val best = search(queryFor(play), listOf(lang)).firstOrNull { !it.machineMade } ?: return null
        return download(best)
    }

    /** A track for a subtitle that was downloaded earlier, or null. */
    fun cachedTrack(s: OsSubtitle): SubtitleTrack? =
        fileFor(s.fileId).takeIf { it.length() > 0 }?.let { track(s, it) }

    /**
     * Downloads [s] (once; later calls reuse the saved file) and returns it as a player subtitle track.
     * Throws with a readable message when the daily quota is used up or the key is rejected.
     */
    suspend fun download(s: OsSubtitle): SubtitleTrack {
        cachedTrack(s)?.let { return it }
        require(configured) { "Online subtitles aren’t available right now" }
        val file = fileFor(s.fileId)
        file.parentFile?.mkdirs()
        val link = requestLink(s.fileId)
        try {
            Http.download(link, file)
        } catch (e: HttpException) {
            throw IllegalStateException("Couldn’t download that subtitle (HTTP ${e.code})")
        }
        return track(s, file)
    }

    private fun fileFor(fileId: Long) = File(app.filesDir, "os_subs/$fileId.srt")

    private fun track(s: OsSubtitle, f: File): SubtitleTrack {
        val lang = s.language.substringBefore('-').lowercase()
        return SubtitleTrack(Uri.fromFile(f).toString(), lang, "${languageName(s.language)} · Online")
    }

    private suspend fun requestLink(fileId: Long): String {
        val body = JSONObject().put("file_id", fileId).put("sub_format", "srt").toString()
        return withKey("download") { key ->
            val r = JSONObject(Http.postJson("${base()}/download", body, 20_000, headers(key)))
            // A 200 without a link is how a key that used up its downloads sometimes answers: treat it like a 406 and rotate.
            r.optString("link").takeIf { it.startsWith("http") } ?: throw HttpException(406, r.toString())
        }
    }

    private fun friendly(e: HttpException): String {
        val msg = runCatching { JSONObject(e.body).optString("message") }.getOrNull().orEmpty()
        return when (e.code) {
            401, 403 -> "Online subtitles aren’t available right now"
            406 -> "Today’s online subtitle downloads are used up. Try again later."
            429 -> "Online subtitles are busy, try again in a moment"
            else -> msg.ifBlank { "Online subtitles error (HTTP ${e.code})" }
        }
    }
}
