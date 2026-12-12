package com.raman.coverflix.manga

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.raman.coverflix.data.CrashGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * The manga library of the active profile: one JSON file per title (details + chapters + read state).
 * State is read and changed on the main thread; files are written on IO.
 */
object MangaStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    // One thread, first in first out: saves can never land out of order.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1) + CrashGuard.handler)
    private val loadLock = Mutex()
    private lateinit var root: File

    val manga = mutableStateMapOf<String, Manga>()
    val categories = mutableStateListOf<MangaCategory>()
    var loadedProfile by mutableStateOf<Int?>(null)
        private set
    var updating by mutableStateOf<String?>(null)
        private set
    var updateErrors by mutableStateOf(0)
        private set

    val library: List<Manga> get() = manga.values.filter { it.inLibrary }

    suspend fun load(c: Context, profile: Int) = loadLock.withLock {
        if (loadedProfile == profile) return@withLock
        MangaPrefs.init(c)
        val dir = File(c.applicationContext.filesDir, "manga/p$profile")
        val (entries, cats) = withContext(Dispatchers.IO) {
            dir.mkdirs()
            val e = dir.listFiles { f -> f.name.startsWith("m_") && f.extension == "json" }.orEmpty().mapNotNull { f ->
                runCatching { json.decodeFromString(Manga.serializer(), f.readText()) }.getOrNull()
            }
            val cs = runCatching {
                json.decodeFromString(ListSerializer(MangaCategory.serializer()), File(dir, "categories.json").readText())
            }.getOrDefault(emptyList())
            e to cs
        }
        root = dir
        manga.clear()
        entries.forEach { manga[it.key] = it }
        categories.clear()
        categories.addAll(cats)
        loadedProfile = profile
    }

    private fun file(key: String) = File(root, "m_${md5(key)}.json")

    fun put(m: Manga) {
        manga[m.key] = m
        persist(m.key)
    }

    private fun persist(key: String) {
        val m = manga[key] ?: return
        val target = file(key)
        io.launch {
            val tmp = File(target.path + ".tmp")
            tmp.writeText(json.encodeToString(Manga.serializer(), m))
            if (!tmp.renameTo(target)) { target.writeText(tmp.readText()); tmp.delete() }
        }
    }

    fun update(key: String, change: (Manga) -> Manga) {
        manga[key]?.let { put(change(it)) }
    }

    fun updateChapters(key: String, urls: Set<String>, change: (MChapter) -> MChapter) =
        update(key) { m -> m.copy(chapters = m.chapters.map { if (it.url in urls) change(it) else it }) }

    // ── Library & categories ──
    fun setInLibrary(key: String, value: Boolean, cats: List<Int> = emptyList()) = update(key) {
        it.copy(inLibrary = value, categories = if (value) cats else emptyList(), addedAt = if (value) System.currentTimeMillis() else 0)
    }

    private fun saveCategories() {
        val snapshot = categories.toList()
        val target = File(root, "categories.json")
        io.launch { target.writeText(json.encodeToString(ListSerializer(MangaCategory.serializer()), snapshot)) }
    }

    fun addCategory(name: String): Int {
        categories.firstOrNull { it.name.equals(name.trim(), true) }?.let { return it.id }
        val id = (categories.maxOfOrNull { it.id } ?: 0) + 1
        categories.add(MangaCategory(id, name.trim()))
        saveCategories()
        return id
    }

    fun renameCategory(id: Int, name: String) {
        val i = categories.indexOfFirst { it.id == id }
        if (i >= 0 && name.isNotBlank()) { categories[i] = MangaCategory(id, name.trim()); saveCategories() }
    }

    fun moveCategory(id: Int, delta: Int) {
        val i = categories.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in categories.indices) return
        categories.add(j, categories.removeAt(i))
        saveCategories()
    }

    fun removeCategory(id: Int) {
        categories.removeAll { it.id == id }
        saveCategories()
        manga.values.filter { id in it.categories }.forEach { put(it.copy(categories = it.categories - id)) }
        if (MangaPrefs.defaultCategory == id) MangaPrefs.defaultCategory = -1
    }

    // ── Reading state ──
    fun setRead(key: String, urls: Set<String>, read: Boolean) {
        val numbers = if (read && MangaPrefs.markDuplicateRead)
            manga[key]?.chapters?.filter { it.url in urls && it.number >= 0 }?.map { it.number }?.toSet().orEmpty() else emptySet()
        update(key) { m ->
            m.copy(chapters = m.chapters.map {
                if (it.url in urls || it.number in numbers) it.copy(read = read, lastPage = if (read) it.lastPage else 0) else it
            })
        }
    }

    fun progress(key: String, chapterUrl: String, page: Int, finished: Boolean) {
        if (MangaPrefs.incognito) return
        updateChapters(key, setOf(chapterUrl)) {
            it.copy(lastPage = page, read = it.read || finished, readAt = System.currentTimeMillis())
        }
        if (finished) manga[key]?.chapters?.firstOrNull { it.url == chapterUrl }?.let { if (MangaPrefs.markDuplicateRead) setRead(key, setOf(chapterUrl), true) }
    }

    fun removeHistory(key: String) = update(key) { m -> m.copy(chapters = m.chapters.map { it.copy(readAt = 0) }) }
    fun clearHistory() = manga.keys.toList().forEach { removeHistory(it) }

    // ── Source refresh ──
    /** Fetches details and chapters. Returns the chapters that are new since the last fetch (empty on the first one). */
    suspend fun refresh(c: Context, key: String, details: Boolean = true): List<MChapter> {
        val current = manga[key] ?: return emptyList()
        val source = MangaHost.get(c).source(current.sourceId) ?: error("Source not installed. Install its extension from Browse.")
        val (fresh, chapters) = withContext(Dispatchers.IO) {
            val sm = current.toSManga()
            val update = source.getMangaUpdate(sm, current.chapters.map { it.toSChapter() }, details, true)
            (if (details) update.manga() else sm) to update.chapters()
        }
        val latest = manga[key] ?: return emptyList()
        val old = latest.chapters.associateBy { it.url }
        val readNumbers = latest.chapters.filter { it.read && it.number >= 0 }.map { it.number }.toSet()
        val now = System.currentTimeMillis()
        val merged = chapters.distinctBy { it.url }.map { s ->
            val number = chapterNumber(s)
            val prev = old[s.url]
            val scan = s.scanlators.joinToString(", ").ifBlank { null }
            prev?.copy(name = s.name, number = number, scanlator = scan, dateUpload = s.date_upload, memo = s.memo.toString())
                ?: MChapter(
                    s.url, s.name, number, scan, s.date_upload,
                    read = MangaPrefs.markDuplicateRead && number in readNumbers,
                    fetchedAt = if (old.isEmpty()) 0 else now, memo = s.memo.toString()
                )
        }
        val added = if (old.isEmpty()) emptyList() else merged.filter { it.url !in old && !it.read }
        put(
            (if (details) latest.merged(fresh) else latest).copy(
                chapters = merged, initialized = true, updatedAt = if (added.isNotEmpty()) now else latest.updatedAt
            )
        )
        return added
    }

    /** Mihon's "update library", honouring the smart-update restrictions. */
    suspend fun updateLibrary(c: Context, categoryId: Int? = null): Map<String, List<MChapter>> {
        if (updating != null) return emptyMap()
        val found = LinkedHashMap<String, List<MChapter>>()
        updateErrors = 0
        try {
            val targets = library.filter { m ->
                (categoryId == null || categoryId in m.categories) &&
                    !(MangaPrefs.skipCompletedUpdates && m.status == eu.kanade.tachiyomi.source.model.SManga.COMPLETED) &&
                    !(MangaPrefs.skipUnreadUpdates && m.unread > 0) &&
                    !(MangaPrefs.skipUnstartedUpdates && !m.started)
            }.sortedBy { it.title }
            targets.forEachIndexed { i, m ->
                updating = "${i + 1}/${targets.size} · ${m.title}"
                try {
                    val added = refresh(c, m.key, details = false)
                    if (added.isNotEmpty()) {
                        found[m.key] = added
                        if (MangaPrefs.downloadNewChapters) MangaDownloads.enqueue(c, m.key, added)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    updateErrors++
                }
            }
        } finally {
            updating = null
        }
        return found
    }

    /** Move a library entry to another source, keeping read state, bookmarks, categories and notes. */
    suspend fun migrate(c: Context, fromKey: String, toKey: String) {
        refresh(c, toKey)
        val from = manga[fromKey] ?: return
        val to = manga[toKey] ?: return
        if (fromKey == toKey) return
        val read = from.chapters.filter { it.read && it.number >= 0 }.map { it.number }.toSet()
        val marks = from.chapters.filter { it.bookmark && it.number >= 0 }.map { it.number }.toSet()
        put(
            to.copy(
                inLibrary = true, categories = from.categories, addedAt = from.addedAt, notes = from.notes,
                readingMode = from.readingMode, orientation = from.orientation,
                chapters = to.chapters.map { it.copy(read = it.read || it.number in read, bookmark = it.bookmark || it.number in marks) }
            )
        )
        setInLibrary(fromKey, false)
    }
}
