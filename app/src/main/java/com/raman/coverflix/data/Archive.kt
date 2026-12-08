package com.raman.coverflix.data

import org.json.JSONArray
import org.json.JSONObject

/** Free, legal, public-domain feature films from the Internet Archive. These can be streamed in-app. */
object Archive {
    suspend fun films(query: String? = null, page: Int = 1): List<Title> {
        val q = buildString {
            append("collection:feature_films AND mediatype:movies")
            if (!query.isNullOrBlank()) append(" AND title:(${query.replace("\"", " ")})")
        }
        val url = "https://archive.org/advancedsearch.php?q=${Http.enc(q)}" +
            "&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=year&fl%5B%5D=description" +
            "&sort%5B%5D=downloads+desc&rows=30&page=$page&output=json"
        val docs = JSONObject(Http.get(url)).optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()
        return (0 until docs.length()).mapNotNull { i ->
            val d = docs.getJSONObject(i)
            val id = d.str("identifier") ?: return@mapNotNull null
            val name = d.opt("title").asText().ifBlank { return@mapNotNull null }
            Title(
                id = id,
                kind = Kind.FREE,
                name = name,
                overview = d.opt("description").asText().replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim(),
                poster = "https://archive.org/services/img/$id",
                backdrop = "https://archive.org/services/img/$id",
                year = d.opt("year").asText().take(4),
                extra = "Free • Public domain"
            )
        }
    }

    /** Picks a playable MP4 from the item's file list. */
    suspend fun streamUrl(id: String): String? {
        val files = JSONObject(Http.get("https://archive.org/metadata/$id", 20_000)).optJSONArray("files") ?: return null
        val mp4 = (0 until files.length()).map { files.getJSONObject(it) }
            .filter { (it.optString("name")).endsWith(".mp4", ignoreCase = true) }
        val pick = mp4.firstOrNull { it.optString("name").contains("512kb", true) }
            ?: mp4.firstOrNull { it.optString("format").contains("h.264", true) }
            ?: mp4.firstOrNull()
            ?: return null
        val path = pick.getString("name").split("/").joinToString("/") { Http.enc(it).replace("+", "%20") }
        return "https://archive.org/download/$id/$path"
    }

    private fun Any?.asText(): String = when (this) {
        is String -> this
        is JSONArray -> if (length() > 0) optString(0) else ""
        is Number -> toString()
        else -> ""
    }
}
