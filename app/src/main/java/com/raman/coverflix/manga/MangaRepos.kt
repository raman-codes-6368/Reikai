package com.raman.coverflix.manga

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.net.URI
import java.util.zip.GZIPInputStream

@Serializable
data class MangaStoreInfo(val url: String, val name: String, val signingKey: String = "")

data class MangaExtension(
    val name: String, val pkg: String, val apkUrl: String, val iconUrl: String?, val lib: String,
    val code: Long, val version: String, val lang: String, val nsfw: Boolean, val store: MangaStoreInfo,
)

// Extension store formats, as in Mihon: the v2 index (protobuf or JSON) and the legacy index.min.json list.
@Serializable
private class NetStore(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val badgeLabel: String = "",
    @ProtoNumber(3) val signingKey: String = "",
    @ProtoNumber(101) val extensionList: NetList? = null,
    @ProtoNumber(102) val extensionListUrl: String? = null,
)

@Serializable
private class NetList(@ProtoNumber(1) val extensions: List<NetExt> = emptyList())

@Serializable
private class NetExt(
    @ProtoNumber(1) val name: String = "",
    @ProtoNumber(2) val packageName: String = "",
    @ProtoNumber(3) val resources: NetRes = NetRes(),
    @ProtoNumber(4) val extensionLib: String = "",
    @ProtoNumber(5) val versionCode: Long = 0,
    @ProtoNumber(6) val versionName: String = "",
    @ProtoNumber(7) val contentWarning: NetWarning = NetWarning.CONTENT_WARNING_UNSPECIFIED,
    @ProtoNumber(8) val sources: List<NetSource> = emptyList(),
)

@Serializable
private class NetRes(@ProtoNumber(1) val apkUrl: String = "", @ProtoNumber(2) val iconUrl: String = "")

@Serializable
private class NetSource(@ProtoNumber(1) val id: Long = 0, @ProtoNumber(2) val name: String = "", @ProtoNumber(3) val language: String = "")

@Serializable
private enum class NetWarning {
    @ProtoNumber(0) CONTENT_WARNING_UNSPECIFIED,
    @ProtoNumber(1) CONTENT_WARNING_SAFE,
    @ProtoNumber(2) CONTENT_WARNING_MIXED,
    @ProtoNumber(3) CONTENT_WARNING_NSFW,
}

@Serializable
private class LegacyExt(
    val name: String, val pkg: String, val apk: String, val lang: String = "", val code: Long = 0,
    val version: String = "", val nsfw: Int = 0,
)

@OptIn(ExperimentalSerializationApi::class)
object MangaRepos {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = true }
    val stores = mutableStateListOf<MangaStoreInfo>()
    private var appCtx: Context? = null

    fun init(c: Context) {
        if (appCtx != null) return
        appCtx = c.applicationContext
        val raw = c.getSharedPreferences("reikai_manga_repos", Context.MODE_PRIVATE).getString("stores", "[]") ?: "[]"
        stores.addAll(runCatching { json.decodeFromString(ListSerializer(MangaStoreInfo.serializer()), raw) }.getOrDefault(emptyList()))
    }

    private fun save() {
        appCtx?.getSharedPreferences("reikai_manga_repos", Context.MODE_PRIVATE)?.edit()
            ?.putString("stores", json.encodeToString(ListSerializer(MangaStoreInfo.serializer()), stores.toList()))?.apply()
    }

    fun put(store: MangaStoreInfo) {
        if (stores.none { it.url == store.url }) { stores.add(store); save() }
    }

    fun remove(store: MangaStoreInfo) { stores.remove(store); save() }

    fun normalize(input: String): String {
        var u = input.trim()
        if (u.startsWith("mihon://", true) || u.startsWith("tachiyomi://", true))
            u = android.net.Uri.parse(u).getQueryParameter("url") ?: u
        if (!u.startsWith("http", true)) u = "https://$u"
        Regex("""^https?://github\.com/([^/]+)/([^/]+?)/?$""", RegexOption.IGNORE_CASE).matchEntire(u)?.let {
            return "https://raw.githubusercontent.com/${it.groupValues[1]}/${it.groupValues[2]}/repo/repo.json"
        }
        return if (Regex("""\.(json|pb)(\.gz)?$""").containsMatchIn(u.substringBefore('?'))) u else u.trimEnd('/') + "/repo.json"
    }

    private suspend fun bytes(url: String): ByteArray = withContext(Dispatchers.IO) {
        val raw = Injekt.get<NetworkHelper>().client.newCall(GET(url)).awaitSuccess().use { it.body.bytes() }
        if (raw.size > 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()) GZIPInputStream(raw.inputStream()).use { it.readBytes() } else raw
    }

    private fun resolve(base: String, ref: String) = runCatching { URI(base).resolve(ref).toString() }.getOrDefault(ref)

    suspend fun fetch(c: Context, input: String): Pair<MangaStoreInfo, List<MangaExtension>> {
        MangaHost.get(c)
        var url = normalize(input)
        // Old list links: prefer repo.json beside them, which can point at the newer index.
        if (url.endsWith("/index.min.json")) {
            val repo = url.removeSuffix("index.min.json") + "repo.json"
            if (runCatching { bytes(repo) }.isSuccess) url = repo
        }
        return read(url, 0)
    }

    private suspend fun read(url: String, depth: Int): Pair<MangaStoreInfo, List<MangaExtension>> {
        require(depth < 3) { "Repository redirects too many times" }
        val data = bytes(url)
        val first = data.firstOrNull { !it.toInt().toChar().isWhitespace() }?.toInt()?.toChar() ?: error("Empty repository")
        if (first == '[') {
            val store = MangaStoreInfo(url, host(url))
            return store to legacy(url, data, store)
        }
        if (first == '{') {
            val obj = json.parseToJsonElement(data.decodeToString()) as JsonObject
            (obj["index_v2"] ?: obj["indexV2"])?.jsonPrimitive?.content?.takeIf { it.startsWith("http") }?.let { return read(it, depth + 1) }
            obj["meta"]?.jsonObject?.let { meta ->
                val store = MangaStoreInfo(
                    url, meta["name"]?.jsonPrimitive?.content ?: host(url),
                    meta["signingKeyFingerprint"]?.jsonPrimitive?.content.orEmpty()
                )
                val list = url.substringBeforeLast('/') + "/index.min.json"
                return store to legacy(list, bytes(list), store)
            }
            return v2(url, json.decodeFromString(NetStore.serializer(), data.decodeToString()))
        }
        return v2(url, ProtoBuf.decodeFromByteArray(NetStore.serializer(), data))
    }

    private suspend fun v2(url: String, net: NetStore): Pair<MangaStoreInfo, List<MangaExtension>> {
        val store = MangaStoreInfo(url, net.name.ifBlank { host(url) }, net.signingKey)
        val list = net.extensionList ?: net.extensionListUrl?.let { ref ->
            val data = bytes(resolve(url, ref))
            if (data.firstOrNull() == '{'.code.toByte()) json.decodeFromString(NetList.serializer(), data.decodeToString())
            else ProtoBuf.decodeFromByteArray(NetList.serializer(), data)
        } ?: error("That link isn’t a manga extension repository")
        return store to list.extensions.map { e ->
            val langs = e.sources.map { it.language }.distinct()
            MangaExtension(
                e.name.removePrefix("Tachiyomi: "), e.packageName, resolve(url, e.resources.apkUrl),
                e.resources.iconUrl.takeIf { it.isNotBlank() }?.let { resolve(url, it) }, e.extensionLib, e.versionCode,
                e.versionName, langs.singleOrNull() ?: "all", e.contentWarning == NetWarning.CONTENT_WARNING_NSFW, store
            )
        }.sortedBy { it.name.lowercase() }
    }

    private fun legacy(url: String, data: ByteArray, store: MangaStoreInfo): List<MangaExtension> {
        val base = url.substringBeforeLast('/')
        return json.decodeFromString(ListSerializer(LegacyExt.serializer()), data.decodeToString())
            .filter { "animeextension" !in it.pkg }
            .map {
                MangaExtension(
                    it.name.removePrefix("Tachiyomi: "), it.pkg, "$base/apk/${it.apk}", "$base/icon/${it.pkg}.png",
                    it.version.substringBeforeLast('.'), it.code, it.version, it.lang, it.nsfw == 1, store
                )
            }.sortedBy { it.name.lowercase() }
    }

    private fun host(url: String): String {
        val u = runCatching { URI(url) }.getOrNull() ?: return "Repository"
        val parts = u.path.orEmpty().split('/').filter { it.isNotBlank() }
        return if (parts.size >= 2 && u.host.orEmpty().contains("github")) "${parts[0]}/${parts[1]}" else u.host ?: "Repository"
    }
}
