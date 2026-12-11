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

/** One OpenSubtitles search hit (one downloadable subtitle file). */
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
 * OpenSubtitles.com REST API v1 (https://api.opensubtitles.com/api/v1): search, download and keep subtitles on disk.
 *
 * Search needs only the API key. Downloads work without an account within the free anonymous quota; signing in with an
 * OpenSubtitles username and password (Settings → Sources → OpenSubtitles) raises the daily quota. Downloaded files are
 * kept in the app's private storage and handed to the player as file:// subtitle tracks.
 */
object OpenSubtitles {
    private const val PREFS = "coverflix_opensubs"
    private const val HOST = "api.opensubtitles.com"
    private val USER_AGENT = "Reikai v${BuildConfig.VERSION_NAME}"

    private var sp: SharedPreferences? = null
    private lateinit var app: Context

    var apiKey by mutableStateOf("")
        private set
    var username by mutableStateOf("")
        private set
    var password by mutableStateOf("")
        private set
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
        apiKey = BuildConfig.OPENSUBTITLES_API_KEY
        p.edit().remove("key").apply() // a key typed in an older version is no longer used
        username = p.getString("user", "").orEmpty()
        password = p.getString("pass", null)?.let { TokenStore.decrypt(it) }.orEmpty()
        languages = p.getString("langs", "en").orEmpty().split(',').map { it.trim().lowercase() }.filter { it.isNotBlank() }.ifEmpty { listOf("en") }
        includeHearingImpaired = p.getBoolean("hi", true)
        offlineAuto = p.getBoolean("offline", true)
    }

    val configured: Boolean get() = apiKey.isNotBlank()
    val signedIn: Boolean get() = username.isNotBlank() && password.isNotBlank()


    fun updateAccount(user: String, pass: String) {
        username = user.trim(); password = pass
        // A new login invalidates the cached token.
        sp?.edit()?.putString("user", username)
            ?.putString("pass", if (pass.isBlank()) "" else TokenStore.encrypt(pass).orEmpty())
            ?.remove("token")?.remove("token_exp")?.remove("base")?.apply()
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

    private fun base(): String = sp?.getString("base", null)?.takeIf { it.isNotBlank() }?.let { "https://$it/api/v1" } ?: "https://$HOST/api/v1"

    private fun headers(token: String? = null): Map<String, String> {
        val h = linkedMapOf("Api-Key" to apiKey, "User-Agent" to USER_AGENT, "Accept" to "application/json")
        if (!token.isNullOrBlank()) h["Authorization"] = "Bearer $token"
        return h
    }

    /** Searches OpenSubtitles. Results are ordered by what most viewers downloaded, trusted uploaders first. */
    suspend fun search(q: OsQuery, languages: List<String> = this.languages): List<OsSubtitle> {
        require(configured) { "Add an OpenSubtitles API key in Settings → Sources" }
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
        val body = fetch("${base()}/subtitles?$qs")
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
        require(configured) { "Add an OpenSubtitles API key in Settings → Sources" }
        val file = fileFor(s.fileId)
        file.parentFile?.mkdirs()
        val link = requestLink(s.fileId)
        try {
            Http.download(link, file)
        } catch (e: HttpException) {
            throw IllegalStateException("OpenSubtitles couldn’t send that file (HTTP ${e.code})")
        }
        return track(s, file)
    }

    private fun fileFor(fileId: Long) = File(app.filesDir, "os_subs/$fileId.srt")

    private fun track(s: OsSubtitle, f: File): SubtitleTrack {
        val lang = s.language.substringBefore('-').lowercase()
        return SubtitleTrack(Uri.fromFile(f).toString(), lang, "${languageName(s.language)} · OpenSubtitles")
    }

    private suspend fun requestLink(fileId: Long): String {
        val body = JSONObject().put("file_id", fileId).put("sub_format", "srt").toString()
        var token = if (signedIn) runCatching { ensureToken(false) }.getOrNull() else null
        var retried = false
        while (true) {
            try {
                val r = JSONObject(Http.postJson("${base()}/download", body, 20_000, headers(token)))
                val link = r.optString("link")
                if (link.startsWith("http")) return link
                throw IllegalStateException(r.optString("message").ifBlank { "OpenSubtitles returned no download link" })
            } catch (e: HttpException) {
                if (e.code == 401 && signedIn && !retried) { // token expired: sign in again once
                    retried = true
                    token = ensureToken(true)
                    continue
                }
                throw IllegalStateException(friendly(e))
            }
        }
    }

    private suspend fun ensureToken(force: Boolean): String? {
        if (!signedIn) return null
        val p = sp ?: return null
        val cached = p.getString("token", null)?.let { TokenStore.decrypt(it) }
        if (!force && !cached.isNullOrBlank() && System.currentTimeMillis() < p.getLong("token_exp", 0L)) return cached
        val login = JSONObject().put("username", username).put("password", password).toString()
        val r = try {
            JSONObject(Http.postJson("https://$HOST/api/v1/login", login, 20_000, headers()))
        } catch (e: HttpException) {
            throw IllegalStateException(if (e.code == 401 || e.code == 403) "OpenSubtitles rejected that username or password" else friendly(e))
        }
        val token = r.optString("token").takeIf { it.isNotBlank() } ?: throw IllegalStateException("OpenSubtitles sign-in failed")
        val host = r.optString("base_url").removePrefix("https://").removePrefix("http://").trimEnd('/')
        p.edit().putString("token", TokenStore.encrypt(token).orEmpty())
            .putLong("token_exp", System.currentTimeMillis() + 22 * 3_600_000L)
            .putString("base", host).apply()
        return token
    }

    /** Checks the saved username and password; returns a one-line result for the settings page. */
    suspend fun testSignIn(): String {
        if (!signedIn) return "Enter your OpenSubtitles username and password first"
        return try { ensureToken(true); "Signed in to OpenSubtitles" } catch (e: Exception) { e.message ?: "Sign-in failed" }
    }

    private suspend fun fetch(url: String): String = try {
        Http.get(url, 20_000, headers(if (signedIn) runCatching { ensureToken(false) }.getOrNull() else null))
    } catch (e: HttpException) {
        throw IllegalStateException(friendly(e))
    }

    private fun friendly(e: HttpException): String {
        val msg = runCatching { JSONObject(e.body).optString("message") }.getOrNull().orEmpty()
        return when (e.code) {
            401 -> msg.ifBlank { "OpenSubtitles needs you to sign in (Settings → Sources → OpenSubtitles)" }
            403 -> "OpenSubtitles rejected the API key"
            406 -> msg.ifBlank { "Daily OpenSubtitles download limit reached. Sign in to your account for more downloads." }
            429 -> "OpenSubtitles is busy, try again in a moment"
            else -> msg.ifBlank { "OpenSubtitles error (HTTP ${e.code})" }
        }
    }
}
