package com.raman.coverflix.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Live TV from M3U playlists: the community iptv-org category lists, plus playlists the user adds. */
object Iptv {
    val categories = listOf(
        "Movies" to "movies", "News" to "news", "Sports" to "sports", "Animation" to "animation",
        "Kids" to "kids", "Entertainment" to "entertainment", "Music" to "music", "Documentary" to "documentary"
    )

    fun categoryUrl(slug: String) = "https://iptv-org.github.io/iptv/categories/$slug.m3u"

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
