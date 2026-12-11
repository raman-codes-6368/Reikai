package com.raman.coverflix.ani

import android.net.Uri
import com.raman.coverflix.data.Http
import com.raman.coverflix.data.softCall
import org.json.JSONArray
import org.json.JSONObject

/** One source an Aniyomi extension provides. */
data class AniSrcInfo(val name: String, val lang: String)

/** One extension listed by an Aniyomi repository's index. */
data class AniExt(
    val name: String, val pkg: String, val apk: String, val lang: String, val code: Int, val version: String,
    val nsfw: Boolean, val sources: List<AniSrcInfo>
) {
    fun apkUrl(base: String): String = if (apk.startsWith("http", true)) apk else "$base/apk/$apk"
}

/** An Aniyomi extension repository: [url] is its index.min.json, [base] the folder it lives in. */
data class AniRepo(val url: String, val name: String, val base: String, val description: String = "")

/**
 * Aniyomi extension repositories: add a repo (index link, repo folder link, GitHub link, `aniyomi://add-repo?url=…`
 * link or `user/repo`), read its index and list the extensions it publishes. Installing and running the extensions is
 * done by [AniHost].
 */
object AniRepos {
    fun normalize(input: String): String {
        var u = input.trim()
        if (u.startsWith("aniyomi://", true) || u.startsWith("tachiyomi://", true)) {
            u = runCatching { Uri.parse(u).getQueryParameter("url") }.getOrNull()?.trim().orEmpty().ifBlank { u }
        }
        if (!u.startsWith("http", true)) {
            u = if (Regex("^[\\w.-]+/[\\w.-]+$").matches(u)) "https://raw.githubusercontent.com/$u/repo/index.min.json" else "https://$u"
        }
        Regex("^https?://github\\.com/([^/]+)/([^/]+?)(?:\\.git)?/?$", RegexOption.IGNORE_CASE).matchEntire(u)?.let {
            u = "https://raw.githubusercontent.com/${it.groupValues[1]}/${it.groupValues[2]}/repo/index.min.json"
        }
        return if (u.substringBefore('?').endsWith(".json", true)) u else u.trimEnd('/') + "/index.min.json"
    }

    private fun baseOf(index: String) = index.substringBefore('?').substringBeforeLast('/')

    private fun nameOf(index: String): String {
        val u = runCatching { java.net.URI(index) }.getOrNull() ?: return "Extension repository"
        val parts = u.path.orEmpty().split('/').filter { it.isNotBlank() }
        return if (u.host.equals("raw.githubusercontent.com", true) && parts.size >= 2) "${parts[0]}/${parts[1]}"
        else u.host ?: "Extension repository"
    }

    suspend fun resolve(input: String): AniRepo {
        val index = normalize(input)
        require(index.startsWith("http", true)) { "Enter an extension repository link" }
        val list = extensionsAt(index)
        require(list.isNotEmpty()) { "That link isn’t an Aniyomi anime extension repository" }
        val base = baseOf(index)
        val meta = softCall { JSONObject(Http.get("$base/repo.json", 10_000)).optJSONObject("meta") }
        val name = meta?.optString("name")?.takeIf { it.isNotBlank() && it != "null" } ?: nameOf(index)
        return AniRepo(index, name, base, "${list.size} extensions")
    }

    suspend fun extensions(repo: AniRepo): List<AniExt> = extensionsAt(repo.url)

    private suspend fun extensionsAt(index: String): List<AniExt> {
        val a = runCatching { JSONArray(Http.get(index, 30_000)) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val pkg = o.optString("pkg").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (!pkg.contains("animeextension")) return@mapNotNull null // a manga repository
            val apk = o.optString("apk").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            AniExt(
                name = o.optString("name").removePrefix("Aniyomi: ").ifBlank { pkg.substringAfterLast('.') },
                pkg = pkg, apk = apk, lang = o.optString("lang"), code = o.optInt("code"),
                version = o.optString("version"), nsfw = o.optInt("nsfw", 0) == 1,
                sources = o.optJSONArray("sources")?.let { s ->
                    (0 until s.length()).mapNotNull { j -> s.optJSONObject(j)?.let { AniSrcInfo(it.optString("name"), it.optString("lang")) } }
                }.orEmpty()
            )
        }.sortedBy { it.name.lowercase() }
    }
}
