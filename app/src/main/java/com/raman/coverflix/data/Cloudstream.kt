package com.raman.coverflix.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * CloudStream repository support: add a repo (full link, cloudstreamrepo:// link or short code), read its manifest and
 * list the plugins it publishes. Installing and running the plugins (.cs3) is done by [com.raman.coverflix.cs.CsHost].
 */
object Cloudstream {
    fun normalize(input: String): String {
        val u = input.trim()
        return when {
            u.startsWith("cloudstreamrepo://", true) -> {
                val rest = u.substring("cloudstreamrepo://".length)
                if (rest.startsWith("http", true)) rest else "https://$rest"
            }
            u.startsWith("http", true) -> u
            u.isNotBlank() && !u.contains('/') && !u.contains('.') -> "https://cutt.ly/$u" // CloudStream short code
            u.isNotBlank() -> "https://$u"
            else -> u
        }
    }

    suspend fun resolve(input: String): CsRepo {
        val url = normalize(input)
        require(url.startsWith("http", true)) { "Enter a repository link, a cloudstreamrepo:// link or a short code" }
        val o = JSONObject(Http.get(url, 20_000))
        val lists = o.optJSONArray("pluginLists")?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }
            ?: emptyList()
        require(o.has("name") && lists.isNotEmpty()) { "That link isn’t a CloudStream repository" }
        return CsRepo(url, o.optString("name", "Repository"), o.optString("description"), lists)
    }

    suspend fun plugins(repo: CsRepo): List<CsPlugin> = coroutineScope {
        repo.pluginLists.map { list -> async { softCall { Http.get(list, 25_000) } } }.awaitAll().filterNotNull()
            .flatMap { text -> withContext(Dispatchers.Default) { parse(text) } }
            .distinctBy { it.internalName.ifBlank { it.url } }
            .sortedBy { it.name.lowercase() }
    }

    private fun parse(text: String): List<CsPlugin> {
        val a = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val url = o.str("url") ?: return@mapNotNull null
            CsPlugin(
                name = o.str("name") ?: o.str("internalName") ?: return@mapNotNull null,
                internalName = o.optString("internalName"),
                url = url, version = o.optInt("version"), description = o.optString("description").takeIf { it != "null" } ?: "",
                authors = o.optJSONArray("authors")?.let { x -> (0 until x.length()).map { x.optString(it) } } ?: emptyList(),
                language = o.optString("language").takeIf { it != "null" } ?: "",
                types = o.optJSONArray("tvTypes")?.let { x -> (0 until x.length()).map { x.optString(it) } } ?: emptyList(),
                icon = o.str("iconUrl")?.takeIf { it.startsWith("http") },
                size = o.optLong("fileSize"), working = o.optInt("status", 1) != 0
            )
        }
    }
}
