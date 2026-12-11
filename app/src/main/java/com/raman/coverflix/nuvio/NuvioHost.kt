package com.raman.coverflix.nuvio

import android.content.Context
import com.raman.coverflix.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One installed scraper, saved as "<id>@<version>@<repoTag>.js" next to a ".meta" file with its display details. */
data class NuvioInstalled(
    val id: String, val version: String, val repoTag: String, val name: String, val types: List<String>, val file: File
) {
    val fileId: String get() = file.nameWithoutExtension
}

/** Downloads Nuvio scrapers from a repository and keeps them on disk. */
class NuvioHost private constructor(private val app: Context) {
    private val dir: File get() = File(app.filesDir, DIR).apply { mkdirs() }

    fun tag(repoUrl: String): String = Integer.toHexString(repoUrl.lowercase().hashCode())

    fun installed(): List<NuvioInstalled> = listInstalled(app)

    suspend fun install(s: NuvioScraper, repoUrl: String) = withContext(Dispatchers.IO) {
        installed().filter { it.id == safe(s.id) && it.repoTag == tag(repoUrl) }.forEach { remove(it) }
        val f = File(dir, "${safe(s.id)}@${safe(s.version)}@${tag(repoUrl)}.js")
        Http.download(s.url, f)
        if (f.length() < 20) { f.delete(); throw IllegalStateException("${s.name} couldn’t be downloaded") }
        File(dir, f.name + ".meta").writeText(
            JSONObject().put("name", s.name).put("types", JSONArray(s.types)).toString()
        )
    }

    fun uninstall(s: NuvioScraper, repoUrl: String) {
        installed().filter { it.id == safe(s.id) && it.repoTag == tag(repoUrl) }.forEach { remove(it) }
    }

    fun uninstallRepo(repoUrl: String) = installed().filter { it.repoTag == tag(repoUrl) }.forEach { remove(it) }

    private fun remove(i: NuvioInstalled) {
        runCatching { i.file.delete(); File(i.file.parentFile, i.file.name + ".meta").delete() }
    }

    fun code(i: NuvioInstalled): String = i.file.readText()

    companion object {
        private const val DIR = "nuvio"
        fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9._-]"), "_")

        fun listInstalled(context: Context): List<NuvioInstalled> =
            File(context.applicationContext.filesDir, DIR).listFiles()?.filter { it.isFile && it.extension == "js" }?.mapNotNull { f ->
                val p = f.nameWithoutExtension.split('@')
                if (p.size < 3) return@mapNotNull null
                val meta = runCatching { JSONObject(File(f.parentFile, f.name + ".meta").readText()) }.getOrNull()
                val types = meta?.optJSONArray("types")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
                NuvioInstalled(p[0], p[1], p[2], meta?.optString("name")?.ifBlank { null } ?: p[0], types, f)
            }.orEmpty()

        @Volatile private var inst: NuvioHost? = null
        fun get(context: Context): NuvioHost = inst ?: synchronized(this) { inst ?: NuvioHost(context.applicationContext).also { inst = it } }
    }
}
