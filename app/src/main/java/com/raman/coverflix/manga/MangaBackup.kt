package com.raman.coverflix.manga

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import java.util.zip.GZIPInputStream

@Serializable
private data class ReikaiBackup(
    val manga: List<Manga> = emptyList(),
    val categories: List<MangaCategory> = emptyList(),
    val stores: List<MangaStoreInfo> = emptyList(),
)

// The subset of Mihon's .tachibk schema that Reikai keeps (same field numbers).
@Serializable
private class TBackup(@ProtoNumber(1) val manga: List<TManga> = emptyList(), @ProtoNumber(2) val categories: List<TCategory> = emptyList())

@Serializable
private class TCategory(@ProtoNumber(1) val name: String = "", @ProtoNumber(2) val order: Long = 0)

@Serializable
private class TManga(
    @ProtoNumber(1) val source: Long = 0,
    @ProtoNumber(2) val url: String = "",
    @ProtoNumber(3) val title: String = "",
    @ProtoNumber(4) val artist: String? = null,
    @ProtoNumber(5) val author: String? = null,
    @ProtoNumber(6) val description: String? = null,
    @ProtoNumber(7) val genre: List<String> = emptyList(),
    @ProtoNumber(8) val status: Int = 0,
    @ProtoNumber(9) val thumbnailUrl: String? = null,
    @ProtoNumber(13) val dateAdded: Long = 0,
    @ProtoNumber(16) val chapters: List<TChapter> = emptyList(),
    @ProtoNumber(17) val categories: List<Long> = emptyList(),
    @ProtoNumber(100) val favorite: Boolean = true,
    @ProtoNumber(103) val viewerFlags: Int? = null,
    @ProtoNumber(104) val history: List<THistory> = emptyList(),
    @ProtoNumber(108) val excludedScanlators: List<String> = emptyList(),
    @ProtoNumber(110) val notes: String = "",
)

@Serializable
private class TChapter(
    @ProtoNumber(1) val url: String = "",
    @ProtoNumber(2) val name: String = "",
    @ProtoNumber(3) val scanlator: String? = null,
    @ProtoNumber(4) val read: Boolean = false,
    @ProtoNumber(5) val bookmark: Boolean = false,
    @ProtoNumber(6) val lastPageRead: Long = 0,
    @ProtoNumber(8) val dateUpload: Long = 0,
    @ProtoNumber(9) val chapterNumber: Float = 0f,
    @ProtoNumber(10) val sourceOrder: Long = 0,
    @ProtoNumber(13) val memo: ByteArray = ByteArray(0),
)

@Serializable
private class THistory(@ProtoNumber(1) val url: String = "", @ProtoNumber(2) val lastRead: Long = 0)

@OptIn(ExperimentalSerializationApi::class)
object MangaBackup {
    private val json = Json { ignoreUnknownKeys = true }

    fun export(): String = json.encodeToString(
        ReikaiBackup.serializer(),
        ReikaiBackup(MangaStore.manga.values.toList(), MangaStore.categories.toList(), MangaRepos.stores.toList())
    )

    /** Restores a Reikai JSON backup or a Mihon .tachibk file, merging into the library. Returns the title count. */
    fun restore(bytes: ByteArray): Int {
        val gzip = bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()
        val data = if (gzip) GZIPInputStream(bytes.inputStream()).use { it.readBytes() } else bytes
        if (data.firstOrNull() == '{'.code.toByte()) {
            val b = json.decodeFromString(ReikaiBackup.serializer(), data.decodeToString())
            val ids = b.categories.associate { it.id to MangaStore.addCategory(it.name) }
            b.manga.forEach { MangaStore.put(merge(it.copy(categories = it.categories.mapNotNull(ids::get)))) }
            b.stores.forEach { MangaRepos.put(it) }
            return b.manga.size
        }
        val b = ProtoBuf.decodeFromByteArray(TBackup.serializer(), data)
        val ids = b.categories.associate { it.order to MangaStore.addCategory(it.name) }
        b.manga.forEach { t ->
            val history = t.history.associate { it.url to it.lastRead }
            val mode = when (t.viewerFlags?.and(7)) {
                1 -> ReadingMode.LEFT_TO_RIGHT; 2 -> ReadingMode.RIGHT_TO_LEFT; 3 -> ReadingMode.VERTICAL
                4 -> ReadingMode.WEBTOON; 5 -> ReadingMode.CONTINUOUS; else -> null
            }
            MangaStore.put(
                merge(
                    Manga(
                        t.source, t.url, t.title, t.thumbnailUrl, t.author, t.artist, t.description, t.genre, t.status,
                        inLibrary = t.favorite, categories = t.categories.mapNotNull(ids::get), addedAt = t.dateAdded,
                        readingMode = mode?.name, excludedScanlators = t.excludedScanlators, notes = t.notes,
                        chapters = t.chapters.sortedBy { it.sourceOrder }.map { c ->
                            MChapter(
                                c.url, c.name, c.chapterNumber, c.scanlator, c.dateUpload, c.read, c.bookmark,
                                c.lastPageRead.toInt(), readAt = history[c.url] ?: 0,
                                memo = c.memo.decodeToString().takeIf { it.startsWith("{") } ?: "{}"
                            )
                        }
                    )
                )
            )
        }
        return b.manga.size
    }

    /** Never lose read state the device already has. */
    private fun merge(incoming: Manga): Manga {
        val local = MangaStore.manga[incoming.key] ?: return incoming
        val mine = local.chapters.associateBy { it.url }
        val chapters = incoming.chapters.map { c ->
            val o = mine[c.url] ?: return@map c
            c.copy(
                read = c.read || o.read, bookmark = c.bookmark || o.bookmark,
                lastPage = maxOf(c.lastPage, o.lastPage), readAt = maxOf(c.readAt, o.readAt)
            )
        }
        return incoming.copy(chapters = chapters.ifEmpty { local.chapters }, inLibrary = incoming.inLibrary || local.inLibrary)
    }
}
