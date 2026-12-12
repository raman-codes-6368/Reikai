package com.raman.coverflix.manga

import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.security.MessageDigest

@Serializable
data class MChapter(
    val url: String,
    val name: String,
    val number: Float = -1f,
    val scanlator: String? = null,
    val dateUpload: Long = 0,
    val read: Boolean = false,
    val bookmark: Boolean = false,
    val lastPage: Int = 0,
    val fetchedAt: Long = 0,
    val readAt: Long = 0,
    val memo: String = "{}",
) {
    fun toSChapter(): SChapter = SChapter.create().also {
        it.url = url
        it.name = name
        @Suppress("DEPRECATION")
        it.chapter_number = number
        it.number = if (number >= 0) formatNumber(number) else null
        it.scanlators = scanlator?.split(", ").orEmpty()
        it.date_upload = dateUpload
        it.memo = parseMemo(memo)
    }
}

@Serializable
data class Manga(
    val sourceId: Long,
    val url: String,
    val title: String,
    val thumbnail: String? = null,
    val author: String? = null,
    val artist: String? = null,
    val description: String? = null,
    val genres: List<String> = emptyList(),
    val status: Int = 0,
    val inLibrary: Boolean = false,
    val categories: List<Int> = emptyList(),
    val addedAt: Long = 0,
    val updatedAt: Long = 0,
    val initialized: Boolean = false,
    val readingMode: String? = null,      // per-title override
    val orientation: String? = null,
    val chapterSort: Int = 0,             // 0 = source order, 1 = number, 2 = upload date
    val filterUnread: Int = 0,            // TriFilter ordinal
    val filterBookmark: Int = 0,
    val filterDownload: Int = 0,
    val excludedScanlators: List<String> = emptyList(),
    val notes: String = "",
    val memo: String = "{}",
    /** Newest first, as sources return them. */
    val chapters: List<MChapter> = emptyList(),
) {
    val key: String get() = keyOf(sourceId, url)
    val unread get() = chapters.count { !it.read }
    val started get() = chapters.any { it.read || it.lastPage > 0 }
    val lastRead get() = chapters.maxOfOrNull { it.readAt } ?: 0L

    fun toSManga(): SManga = SManga.create().also {
        it.url = url
        it.title = title
        it.thumbnail_url = thumbnail
        it.author = author
        it.artist = artist
        it.description = description
        it.genres = genres
        it.status = status
        it.initialized = initialized
        it.memo = parseMemo(memo)
    }

    /** Copy details a source returned, never blanking a field we already have. */
    fun merged(s: SManga): Manga = copy(
        title = runCatching { s.title }.getOrNull()?.takeIf { it.isNotBlank() } ?: title,
        thumbnail = s.thumbnail_url?.takeIf { it.isNotBlank() } ?: thumbnail,
        author = s.author ?: author,
        artist = s.artist ?: artist,
        description = s.description ?: description,
        genres = s.genres.ifEmpty { genres },
        status = if (s.status != SManga.UNKNOWN) s.status else status,
        memo = s.memo.toString(),
    )

    /** Next chapter to read: oldest unread in reading order. */
    fun nextUnread(): MChapter? = chapters.lastOrNull { !it.read && it.scanlator !in excludedScanlators }

    val statusLabel: String get() = when (status) {
        SManga.ONGOING -> "Ongoing"
        SManga.COMPLETED -> "Completed"
        SManga.LICENSED -> "Licensed"
        SManga.PUBLISHING_FINISHED -> "Publishing finished"
        SManga.CANCELLED -> "Cancelled"
        SManga.ON_HIATUS -> "On hiatus"
        else -> "Unknown"
    }

    companion object {
        fun keyOf(sourceId: Long, url: String) = "$sourceId|$url"
        fun from(sourceId: Long, s: SManga) = Manga(sourceId, s.url, s.title).merged(s)
    }
}

@Serializable
data class MangaCategory(val id: Int, val name: String)

fun parseMemo(s: String): JsonObject = runCatching { Json.parseToJsonElement(s) as JsonObject }.getOrDefault(JsonObject(emptyMap()))

fun formatNumber(n: Float): String = if (n % 1f == 0f) n.toInt().toString() else n.toString()

private val numberRegex = Regex("""(?i)(?:ch(?:apter|\.)?\s*)(\d+(?:\.\d+)?)""")
private val anyNumber = Regex("""\d+(?:\.\d+)?""")

/** Best-effort chapter number: what the source says, else the number in the name. */
fun chapterNumber(c: SChapter): Float {
    c.number?.toFloatOrNull()?.let { return it }
    @Suppress("DEPRECATION")
    if (c.chapter_number >= 0f) return c.chapter_number
    return (numberRegex.find(c.name)?.groupValues?.get(1) ?: anyNumber.find(c.name)?.value)?.toFloatOrNull() ?: -1f
}

fun md5(s: String): String = MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
