package com.raman.coverflix.data

import org.json.JSONArray
import org.json.JSONObject

/** Anime metadata from Jikan (unofficial MyAnimeList API, no key needed). */
object Jikan {
    private const val BASE = "https://api.jikan.moe/v4"

    suspend fun list(path: String): List<Title> {
        val arr = JSONObject(Http.get("$BASE$path")).optJSONArray("data") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { parse(arr.getJSONObject(it)) }.distinctBy { it.id }
    }

    suspend fun search(q: String): List<Title> = list("/anime?q=${Http.enc(q)}&limit=15&sfw=true")

    private fun parse(o: JSONObject): Title? {
        val name = o.str("title_english") ?: o.str("title") ?: return null
        val poster = o.optJSONObject("images")?.optJSONObject("jpg")?.let { it.str("large_image_url") ?: it.str("image_url") }
        val eps = o.optInt("episodes").takeIf { it > 0 }?.let { "$it eps" }
        val extra = listOfNotNull(o.str("type"), eps).joinToString(" • ")
        val year = if (o.isNull("year")) o.optJSONObject("aired")?.optJSONObject("prop")?.optJSONObject("from")?.optInt("year")?.takeIf { it > 0 }?.toString() ?: "" else o.optInt("year").toString()
        return Title(
            id = o.getInt("mal_id").toString(),
            kind = Kind.ANIME,
            name = name,
            overview = o.optString("synopsis").takeIf { it != "null" } ?: "",
            poster = poster,
            backdrop = poster,
            year = year,
            rating = o.optDouble("score", 0.0),
            extra = extra,
            status = statusLabel(o.str("status")),
            malId = o.getInt("mal_id").toString(),
            episodes = o.optInt("episodes")
        )
    }

    suspend fun detail(id: String): Detail {
        val o = JSONObject(Http.get("$BASE/anime/$id/full")).optJSONObject("data") ?: return Detail()
        val genres = o.optJSONArray("genres")?.names() ?: emptyList()
        val streaming = o.optJSONArray("streaming")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                a.getJSONObject(i).let { s -> s.str("name")?.let { Provider(it, s.str("url")) } }
            }
        } ?: emptyList()
        val trailer = o.optJSONObject("trailer")?.str("url")
        val dur = o.str("duration")?.replace(" per ep", "") ?: ""
        val studios = o.optJSONArray("studios")?.names().orEmpty()
        val info = listOfNotNull(
            o.str("title_japanese")?.let { "Japanese title" to it },
            o.str("type")?.let { "Format" to it },
            statusLabel(o.str("status")).ifBlank { null }?.let { "Status" to it },
            o.optInt("episodes").takeIf { it > 0 }?.let { "Episodes" to "$it" },
            dur.takeIf { it.isNotBlank() }?.let { "Episode length" to it },
            o.optJSONObject("aired")?.str("string")?.let { "Aired" to it },
            o.str("season")?.let { "Season" to "${it.replaceFirstChar { c -> c.uppercase() }} ${o.optInt("year").takeIf { y -> y > 0 } ?: ""}".trim() },
            studios.takeIf { it.isNotEmpty() }?.let { "Studio" to it.joinToString(", ") },
            o.str("source")?.let { "Source" to it },
            o.str("rating")?.let { "Rating" to it },
            "MyAnimeList" to "#$id"
        )
        val ytId = o.optJSONObject("trailer")?.str("youtube_id")
        return Detail(
            genres = genres,
            trailerUrl = trailer,
            providers = streaming + Provider("MyAnimeList", "https://myanimelist.net/anime/$id"),
            runtime = dur,
            status = statusLabel(o.str("status")),
            videos = listOfNotNull(ytId?.let { Video("Official trailer", it) }),
            info = info
        )
    }

    private fun JSONArray.names(): List<String> = (0 until length()).mapNotNull { getJSONObject(it).str("name") }
}
