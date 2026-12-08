package com.raman.coverflix.data

import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Turns a YouTube trailer id into a direct stream URL, so the details page can play it in ExoPlayer
 * (no embedded YouTube page). Asks YouTube's player API as a few app clients and prefers the HLS master playlist,
 * which carries video and audio in one URL; falls back to the best progressive MP4.
 */
object YouTubeTrailer {
    class Source(val url: String, val userAgent: String)

    private class Client(val key: String, val id: String, val version: String, val userAgent: String, val context: JSONObject)

    private val clients = listOf(
        Client(
            "visionos", "101", "1.02",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
            JSONObject().put("clientName", "VISIONOS").put("clientVersion", "1.02").put("deviceMake", "Apple")
                .put("deviceModel", "RealityDevice17,1").put("osName", "visionOS").put("osVersion", "26.5.23O471").put("hl", "en").put("gl", "US")
        ),
        Client(
            "android", "3", "20.10.35", "com.google.android.youtube/20.10.35 (Linux; U; Android 14; en_US) gzip",
            JSONObject().put("clientName", "ANDROID").put("clientVersion", "20.10.35").put("osName", "Android").put("osVersion", "14")
                .put("platform", "MOBILE").put("androidSdkVersion", 34).put("hl", "en").put("gl", "US")
        ),
        Client(
            "ios", "5", "20.10.1", "com.google.ios.youtube/20.10.1 (iPhone16,2; U; CPU iOS 17_4 like Mac OS X)",
            JSONObject().put("clientName", "IOS").put("clientVersion", "20.10.1").put("deviceModel", "iPhone16,2")
                .put("osName", "iPhone").put("osVersion", "17.4.0.21E219").put("platform", "MOBILE").put("hl", "en").put("gl", "US")
        )
    )

    private const val WEB_UA = "Mozilla/5.0 (Linux; Android 12; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"
    private val cache = ConcurrentHashMap<String, Source>()

    suspend fun resolve(videoId: String): Source? {
        cache[videoId]?.let { return it }
        val found = runCatching { fetch(videoId) }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: return null
        cache[videoId] = found
        return found
    }

    private suspend fun fetch(videoId: String): Source? {
        val page = Http.get("https://www.youtube.com/watch?v=$videoId&hl=en", 20_000, mapOf("User-Agent" to WEB_UA, "Accept-Language" to "en-US,en;q=0.9"))
        val apiKey = Regex("\"INNERTUBE_API_KEY\":\"([^\"]+)\"").find(page)?.groupValues?.get(1) ?: return null
        val visitor = Regex("\"VISITOR_DATA\":\"([^\"]+)\"").find(page)?.groupValues?.get(1)
        var progressive: Source? = null
        var progressiveHeight = 0
        for (c in clients) {
            val response = runCatching {
                val body = JSONObject().put("videoId", videoId).put("contentCheckOk", true).put("racyCheckOk", true)
                    .put("context", JSONObject().put("client", c.context))
                    .put("playbackContext", JSONObject().put("contentPlaybackContext", JSONObject().put("html5Preference", "HTML5_PREF_WANTS")))
                val headers = buildMap {
                    put("User-Agent", c.userAgent); put("Origin", "https://www.youtube.com")
                    put("X-YouTube-Client-Name", c.id); put("X-YouTube-Client-Version", c.version)
                    if (!visitor.isNullOrBlank()) put("X-Goog-Visitor-Id", visitor)
                }
                JSONObject(Http.postJson("https://www.youtube.com/youtubei/v1/player?key=$apiKey", body.toString(), 20_000, headers))
            }.onFailure { if (it is CancellationException) throw it }.getOrNull() ?: continue
            val streaming = response.optJSONObject("streamingData") ?: continue
            streaming.optString("hlsManifestUrl").takeIf { it.isNotBlank() }?.let { return Source(it, c.userAgent) }
            val formats = streaming.optJSONArray("formats") ?: continue
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val url = f.optString("url").takeIf { it.isNotBlank() } ?: continue
                if (!f.optString("mimeType").contains("mp4")) continue
                val h = f.optInt("height")
                if (h > progressiveHeight) { progressiveHeight = h; progressive = Source(url, c.userAgent) }
            }
        }
        return progressive
    }
}
