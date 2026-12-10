package com.raman.coverflix.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the viewer was watching when the app went away. The player writes it as soon as a stream starts and clears it
 * only when the viewer closes the player on purpose. While the process is still alive the app simply comes back as it
 * was (see LiveState in App.kt). After the process is gone (swiped from recents, killed by Android) the next launch
 * starts normally on the Movies tab and this session waits in the mini player, paused at the same second.
 */
object PlaybackSession {
    private const val PREFS = "reikai_session"
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000 // only offered back in the mini player, so a week is fine

    class Saved(val url: String, val title: String, val ctx: PlayCtx?, val pos: Long, val profile: Int)

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(c: Context, url: String, title: String, ctx: PlayCtx?, pos: Long = 0L) {
        val profile = c.applicationContext.getSharedPreferences("coverflix", Context.MODE_PRIVATE).getInt("active_profile", 0)
        val o = JSONObject().put("url", url).put("title", title).put("pos", pos).put("at", System.currentTimeMillis())
            .put("profile", profile)
        if (ctx != null) o.put("ctx", ctxJson(ctx))
        sp(c).edit().putString("session", o.toString()).apply()
    }

    /** Cheap: rewrites only the position and the timestamp. */
    fun updatePos(c: Context, pos: Long) {
        val sp = sp(c)
        val raw = sp.getString("session", null) ?: return
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return
        sp.edit().putString("session", o.put("pos", pos.coerceAtLeast(0L)).put("at", System.currentTimeMillis()).toString()).apply()
    }

    fun clear(c: Context) {
        sp(c).edit().remove("session").apply()
    }

    fun load(c: Context): Saved? {
        val raw = sp(c).getString("session", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            if (System.currentTimeMillis() - o.optLong("at") > MAX_AGE_MS) { clear(c); return null }
            Saved(o.getString("url"), o.optString("title"), o.optJSONObject("ctx")?.let(::ctxFrom), o.optLong("pos"), o.optInt("profile", -1))
        }.getOrNull()
    }

    private fun mapJson(m: Map<String, String>) = JSONObject().also { o -> m.forEach { (k, v) -> o.put(k, v) } }

    private fun mapFrom(o: JSONObject?): Map<String, String> {
        if (o == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        o.keys().forEach { k -> out[k] = o.optString(k) }
        return out
    }

    private fun subsJson(list: List<SubtitleTrack>) = JSONArray().also { a ->
        list.take(40).forEach { a.put(JSONObject().put("url", it.url).put("lang", it.lang).put("label", it.label)) }
    }

    private fun subsFrom(a: JSONArray?): List<SubtitleTrack> {
        if (a == null) return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            SubtitleTrack(o.optString("url"), o.optString("lang"), o.optString("label"))
        }
    }

    private fun streamJson(s: Stream) = JSONObject().put("addon", s.addon).put("name", s.name).put("title", s.title).put("url", s.url)
        .put("headers", mapJson(s.headers)).put("external", s.external).put("subs", subsJson(s.subtitles))
        .put("quality", s.quality).put("torrent", s.torrent).put("fileIdx", s.fileIdx ?: JSONObject.NULL)

    private fun streamFrom(o: JSONObject) = Stream(
        addon = o.optString("addon"), name = o.optString("name"), title = o.optString("title"), url = o.optString("url"),
        headers = mapFrom(o.optJSONObject("headers")), external = o.optBoolean("external"),
        subtitles = subsFrom(o.optJSONArray("subs")), quality = o.optInt("quality"), torrent = o.optBoolean("torrent"),
        fileIdx = if (o.isNull("fileIdx")) null else o.optInt("fileIdx")
    )

    private fun ctxJson(c: PlayCtx) = JSONObject().put("title", c.title.toJson()).put("videoId", c.videoId).put("label", c.label)
        .put("headers", mapJson(c.headers)).put("episode", c.episode).put("subs", subsJson(c.subtitles))
        .put("fileIdx", c.fileIdx ?: JSONObject.NULL).put("streamType", c.streamType).put("source", c.source)
        .put("language", c.language)
        .put("alternates", JSONArray().also { a -> c.alternates.take(6).forEach { a.put(streamJson(it)) } })

    private fun ctxFrom(o: JSONObject): PlayCtx {
        val alt = o.optJSONArray("alternates")
        return PlayCtx(
            title = Title.fromJson(o.getJSONObject("title")), videoId = o.optString("videoId"), label = o.optString("label"),
            headers = mapFrom(o.optJSONObject("headers")), episode = o.optInt("episode"), subtitles = subsFrom(o.optJSONArray("subs")),
            fileIdx = if (o.isNull("fileIdx")) null else o.optInt("fileIdx"),
            streamType = o.optString("streamType"), source = o.optString("source"),
            alternates = if (alt == null) emptyList() else (0 until alt.length()).mapNotNull { alt.optJSONObject(it)?.let(::streamFrom) },
            language = o.optString("language")
        )
    }
}
