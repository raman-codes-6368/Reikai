package com.raman.coverflix.nuvio

import com.raman.coverflix.data.Http
import org.json.JSONObject

/** A Nuvio plugin repository: [url] is its manifest.json. */
data class NuvioRepo(val url: String, val name: String, val description: String)

/** One scraper a Nuvio repository publishes. */
data class NuvioScraper(
    val id: String, val name: String, val description: String, val version: String, val author: String,
    val types: List<String>, val url: String, val formats: List<String>, val languages: List<String>,
    val icon: String?, val enabled: Boolean
)

/**
 * Nuvio plugin repositories: add one with its manifest.json link, a GitHub / Codeberg repository link or a folder link,
 * read the manifest and list the scrapers it publishes. Running the scrapers is done by [NuvioRuntime].
 */
object NuvioRepos {
    /** Every manifest address worth trying for [input], best first. */
    fun candidates(input: String): List<String> {
        var u = input.trim()
        if (u.startsWith("nuvio://", true)) u = u.substringAfter("://")
        if (!u.startsWith("http", true)) u = "https://$u"
        if (u.substringBefore('?').endsWith(".json", true)) return listOf(u)
        val gh = Regex("^https?://github\\.com/([^/]+)/([^/]+?)(?:\\.git)?(?:/tree/([^/]+)(?:/(.*?))?)?/?$", RegexOption.IGNORE_CASE).matchEntire(u)
        if (gh != null) {
            val (user, repo, branch, path) = gh.destructured
            val dir = if (path.isBlank()) "" else path.trim('/') + "/"
            val branches = if (branch.isNotBlank()) listOf(branch) else listOf("main", "master")
            return branches.map { "https://raw.githubusercontent.com/$user/$repo/$it/${dir}manifest.json" }
        }
        val cb = Regex("^https?://codeberg\\.org/([^/]+)/([^/]+?)/?$", RegexOption.IGNORE_CASE).matchEntire(u)
        if (cb != null) {
            val (user, repo) = cb.destructured
            return listOf("main", "master").map { "https://codeberg.org/$user/$repo/raw/branch/$it/manifest.json" }
        }
        return listOf(u.trimEnd('/') + "/manifest.json")
    }

    suspend fun resolve(input: String): NuvioRepo {
        var last: Exception? = null
        for (url in candidates(input)) {
            try {
                val o = JSONObject(Http.get(url, 20_000))
                val scrapers = o.optJSONArray("scrapers")
                require(scrapers != null && scrapers.length() > 0) { "That link isn’t a Nuvio plugin repository" }
                return NuvioRepo(url, o.optString("name").takeIf { it.isNotBlank() } ?: "Nuvio repository", o.optString("description").takeIf { it != "null" } ?: "")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
            }
        }
        throw IllegalArgumentException(last?.message?.takeIf { it.startsWith("That link") } ?: "That link isn’t a Nuvio plugin repository")
    }

    suspend fun scrapers(repo: NuvioRepo): List<NuvioScraper> {
        val o = JSONObject(Http.get(repo.url, 25_000))
        val a = o.optJSONArray("scrapers") ?: return emptyList()
        val base = repo.url.substringBefore('?').substringBeforeLast('/')
        fun strings(x: org.json.JSONArray?) = x?.let { l -> (0 until l.length()).map { l.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
        return (0 until a.length()).mapNotNull { i ->
            val s = a.optJSONObject(i) ?: return@mapNotNull null
            val file = s.optString("filename").takeIf { it.isNotBlank() && it != "null" } ?: return@mapNotNull null
            val id = s.optString("id").takeIf { it.isNotBlank() } ?: file.substringAfterLast('/').substringBeforeLast('.')
            NuvioScraper(
                id = id, name = s.optString("name").takeIf { it.isNotBlank() } ?: id,
                description = s.optString("description").takeIf { it != "null" } ?: "",
                version = s.optString("version").takeIf { it.isNotBlank() && it != "null" } ?: "0",
                author = s.optString("author").takeIf { it != "null" } ?: "",
                types = strings(s.optJSONArray("supportedTypes")),
                url = if (file.startsWith("http", true)) file else "$base/${file.trimStart('/')}",
                formats = strings(s.optJSONArray("formats")), languages = strings(s.optJSONArray("contentLanguage")),
                icon = (s.optString("icon").ifBlank { s.optString("logo") }).takeIf { it.startsWith("http") },
                enabled = s.optBoolean("enabled", true)
            )
        }.sortedBy { it.name.lowercase() }
    }
}
