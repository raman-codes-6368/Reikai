package com.raman.coverflix.data

import android.content.Context
import android.telephony.TelephonyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale

/** Live TV from M3U playlists: the community iptv-org category lists, plus playlists the user adds. */
object Iptv {
    val categories = listOf(
        "Movies" to "movies", "News" to "news", "Sports" to "sports", "Animation" to "animation",
        "Kids" to "kids", "Entertainment" to "entertainment", "Music" to "music", "Documentary" to "documentary"
    )

    fun categoryUrl(slug: String) = "https://iptv-org.github.io/iptv/categories/$slug.m3u"

    // ── Per-country channels ──────────────────────────────────────────────────────────────────────────────────────
    // A country's list merges two community sources: iptv-org (huge, tagged by category) and Free-TV (smaller, hand-checked,
    // mostly HD). Duplicates are dropped keeping the better stream, and the best quality comes first.
    private const val FREE_TV = "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlist.m3u8"
    private const val SCHEME = "reikai://country/"

    fun countryAllUrl(cc: String) = SCHEME + cc.uppercase()
    fun countryUrl(cc: String, slug: String) = SCHEME + cc.uppercase() + "#" + slug
    fun isCountryUrl(url: String) = url.startsWith(SCHEME)

    private fun iptvOrgCountryUrl(cc: String): String {
        val code = if (cc.equals("GB", true)) "uk" else cc.lowercase()
        return "https://iptv-org.github.io/iptv/countries/$code.m3u"
    }

    /** Where the phone is: the mobile network's country, else the SIM's, else the system region. Needs no permission. */
    fun detectCountry(context: Context): String {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val code = tm?.networkCountryIso?.takeIf { it.length == 2 }
            ?: tm?.simCountryIso?.takeIf { it.length == 2 }
            ?: Locale.getDefault().country.takeIf { it.length == 2 }
            ?: "US"
        return code.uppercase()
    }

    fun countryName(cc: String): String = Locale("", cc).getDisplayCountry(Locale.ENGLISH).ifBlank { cc }

    fun flag(cc: String): String =
        if (cc.length != 2) "\uD83C\uDF0D" else String(Character.toChars(0x1F1E6 + (cc[0].uppercaseChar() - 'A'))) +
            String(Character.toChars(0x1F1E6 + (cc[1].uppercaseChar() - 'A')))

    private val countryCache = HashMap<String, List<Channel>>()
    private val countryMutex = Mutex()
    @Volatile private var freeTvCache: List<Pair<Set<String>, Channel>>? = null

    fun clearCache() { countryCache.clear(); freeTvCache = null }

    /** Channels for a `reikai://country/XX[#category]` source. */
    suspend fun loadCountrySource(url: String): List<Channel> {
        val body = url.removePrefix(SCHEME)
        val cc = body.substringBefore('#')
        val slug = body.substringAfter('#', "")
        val all = loadCountry(cc)
        return if (slug.isEmpty()) all else all.filter { it.group.contains(slug, ignoreCase = true) }
    }

    suspend fun loadCountry(cc: String): List<Channel> = countryMutex.withLock {
        countryCache[cc]?.let { return@withLock it }
        val (org, free) = coroutineScope {
            val a = async { runCatching { load(iptvOrgCountryUrl(cc)) } }
            val b = async { runCatching { freeTv(cc) } }
            a.await() to b.await()
        }
        if (org.isFailure && free.isFailure) throw (org.exceptionOrNull() ?: Exception("No channels for $cc"))
        val freeList = free.getOrDefault(emptyList())
        val freeUrls = freeList.map { it.url }.toSet()
        val orgList = org.getOrDefault(emptyList())
        fun score(c: Channel) = rank(c) + if (c.url in freeUrls) 2 else 0
        val merged = (freeList + orgList)
            .filter { playable(it.url) }
            .distinctBy { it.url }
            .groupBy { normName(it.name) }
            .map { (_, g) ->
                val best = g.maxByOrNull { score(it) }!!
                // The category tag lives on the iptv-org copy; keep it when the Free-TV copy wins.
                best.copy(group = g.map { it.group }.firstOrNull { it.isNotBlank() } ?: "", logo = best.logo ?: g.firstNotNullOfOrNull { it.logo })
            }
            .sortedWith(compareByDescending<Channel> { score(it) }.thenBy { it.name.lowercase() })
        if (merged.isNotEmpty()) countryCache[cc] = merged
        merged
    }

    private suspend fun freeTv(cc: String): List<Channel> {
        val all = freeTvCache ?: withContext(Dispatchers.Default) { parseFreeTv(Http.get(FREE_TV, 30_000)) }.also { freeTvCache = it }
        val want = if (cc.equals("GB", true)) setOf("GB", "UK") else setOf(cc.uppercase())
        return all.filter { (countries, _) -> countries.any { it in want } }.map { it.second }
    }

    private fun parseFreeTv(text: String): List<Pair<Set<String>, Channel>> {
        val out = ArrayList<Pair<Set<String>, Channel>>()
        var name: String? = null; var logo: String? = null; var countries: Set<String> = emptySet()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXTINF")) {
                name = line.substringAfterLast(",").trim()
                logo = attr(line, "tvg-logo")
                countries = (attr(line, "tvg-country") ?: "").split(';', ',', ' ').map { it.trim().uppercase() }.filter { it.length == 2 }.toSet()
            } else if (line.isNotEmpty() && !line.startsWith("#")) {
                val n = name
                // Ⓨ / Ⓣ mark YouTube and Twitch relays, which a plain video player can't open.
                if (n != null && countries.isNotEmpty() && 'Ⓨ' !in n && 'Ⓣ' !in n) {
                    out.add(countries to Channel(cleanName(n).ifBlank { "Channel" }, logo?.takeIf { it.isNotBlank() }, "", line))
                }
                name = null; logo = null
            }
        }
        return out
    }

    private val circled = Regex("[\u24B6-\u24E9]")
    private fun cleanName(n: String) = n.replace(circled, "").replace(Regex("\\s+"), " ").trim()
    private fun normName(n: String) = cleanName(n).lowercase().replace(Regex("\\(.*?\\)|\\[.*?]"), "").replace(Regex("[^\\p{L}\\p{N}]+"), "")
    private fun playable(url: String) = !url.contains("youtube.com", true) && !url.contains("youtu.be", true) && !url.contains("twitch.tv", true)

    /** Rough stream quality from the tags playlists put in channel names. Higher is better. */
    fun rank(c: Channel): Int {
        val n = c.name
        var r = when {
            Regex("2160|\\b4K\\b|1080|\\bFHD\\b", RegexOption.IGNORE_CASE).containsMatchIn(n) -> 9
            Regex("720|\\bHD\\b", RegexOption.IGNORE_CASE).containsMatchIn(n) -> 8
            Regex("576|480|\\bSD\\b").containsMatchIn(n) -> 4
            Regex("360|240").containsMatchIn(n) -> 2
            else -> 6
        }
        if (n.contains("geo-blocked", true) || n.contains("not 24/7", true)) r -= 3
        if (c.logo != null) r += 1
        return r
    }

    /** Loads any live source: a plain M3U URL or a per-country one. */
    suspend fun loadAny(url: String): List<Channel> = if (isCountryUrl(url)) loadCountrySource(url) else load(url)

    suspend fun load(url: String): List<Channel> = withContext(Dispatchers.Default) { parse(Http.get(url, 30_000)) }

    fun parse(text: String): List<Channel> {
        val out = ArrayList<Channel>()
        var name: String? = null
        var logo: String? = null
        var group = ""
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXTINF")) {
                name = line.substringAfterLast(",").trim()
                logo = attr(line, "tvg-logo")
                group = attr(line, "group-title") ?: ""
            } else if (line.isNotEmpty() && !line.startsWith("#")) {
                if (name != null) out += Channel(name.ifBlank { "Channel" }, logo?.takeIf { it.isNotBlank() }, group, line)
                name = null
                logo = null
            }
        }
        return out
    }

    private fun attr(line: String, key: String): String? =
        Regex("$key=\"([^\"]*)\"").find(line)?.groupValues?.get(1)
}
