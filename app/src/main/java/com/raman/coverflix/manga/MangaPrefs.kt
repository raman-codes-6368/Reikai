package com.raman.coverflix.manga

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class ReadingMode(val label: String) {
    RIGHT_TO_LEFT("Paged (right to left)"), LEFT_TO_RIGHT("Paged (left to right)"),
    VERTICAL("Paged (vertical)"), WEBTOON("Long strip"), CONTINUOUS("Long strip with gaps");
    val paged get() = this == RIGHT_TO_LEFT || this == LEFT_TO_RIGHT || this == VERTICAL
}
enum class Orientation(val label: String) {
    FREE("Free"), PORTRAIT("Portrait"), LANDSCAPE("Landscape"),
    LOCKED_PORTRAIT("Locked portrait"), LOCKED_LANDSCAPE("Locked landscape"), REVERSE_PORTRAIT("Reverse portrait")
}
enum class TapZones(val label: String) {
    DEFAULT("Default"), L_SHAPED("L shaped"), KINDLISH("Kindle-ish"), EDGE("Edge"), RIGHT_LEFT("Right and left"), DISABLED("Disabled")
}
enum class TapInvert(val label: String) { NONE("None"), HORIZONTAL("Horizontal"), VERTICAL("Vertical"), BOTH("Both") }
enum class ScaleType(val label: String) {
    FIT_SCREEN("Fit screen"), STRETCH("Stretch"), FIT_WIDTH("Fit width"), FIT_HEIGHT("Fit height"), ORIGINAL("Original size"), SMART("Smart fit")
}
enum class ReaderBackground(val label: String) { BLACK("Black"), GRAY("Gray"), WHITE("White"), AUTO("Automatic") }
enum class FilterBlend(val label: String) { DEFAULT("Default"), MULTIPLY("Multiply"), SCREEN("Screen"), OVERLAY("Overlay"), LIGHTEN("Lighten"), DARKEN("Darken") }
enum class LibrarySort(val label: String) {
    TITLE("Alphabetical"), LAST_READ("Last read"), LAST_UPDATE("Last chapter fetch"), UNREAD("Unread count"), TOTAL("Total chapters"), ADDED("Date added")
}
enum class LibraryDisplay(val label: String) { COMPACT("Compact grid"), COMFORTABLE("Comfortable grid"), LIST("List") }
enum class TriFilter(val label: String) { OFF("Any"), YES("Only"), NO("Exclude") }

/** Every manga setting, as Compose state backed by SharedPreferences. Mirrors Mihon's reader/library/download/browse options. */
object MangaPrefs {
    private lateinit var sp: SharedPreferences

    fun init(c: Context) {
        if (!::sp.isInitialized) sp = c.applicationContext.getSharedPreferences("reikai_manga", Context.MODE_PRIVATE)
    }

    private class Stored<T>(val read: (SharedPreferences, String) -> T, val write: SharedPreferences.Editor.(String, T) -> Unit) :
        ReadWriteProperty<Any?, T> {
        private val state = mutableStateOf<Any?>(UNSET)
        @Suppress("UNCHECKED_CAST")
        override fun getValue(thisRef: Any?, property: KProperty<*>): T {
            val v = state.value
            // No state write during composition: fall back to disk until the first set().
            return if (v === UNSET) read(sp, property.name) else v as T
        }
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state.value = value
            sp.edit().apply { write(property.name, value) }.apply()
        }
    }

    private val UNSET = Any()
    private fun bool(d: Boolean) = Stored({ s, k -> s.getBoolean(k, d) }) { k, v -> putBoolean(k, v) }
    private fun int(d: Int) = Stored({ s, k -> s.getInt(k, d) }) { k, v -> putInt(k, v) }
    private fun strings() = Stored({ s, k -> s.getStringSet(k, emptySet())!!.toSet() }) { k, v: Set<String> -> putStringSet(k, v) }
    private inline fun <reified E : Enum<E>> enum(d: E) =
        Stored({ s, k -> enumValues<E>().firstOrNull { it.name == s.getString(k, null) } ?: d }) { k, v: E -> putString(k, v.name) }

    // Reader: general
    var readingMode by enum(ReadingMode.RIGHT_TO_LEFT)
    var orientation by enum(Orientation.FREE)
    var background by enum(ReaderBackground.BLACK)
    var fullscreen by bool(true)
    var drawUnderCutout by bool(true)
    var keepScreenOn by bool(true)
    var showPageNumber by bool(true)
    var showReadingMode by bool(true)
    var pageTransitions by bool(true)
    var flashOnPageChange by bool(false)
    var flashWhite by bool(false)
    var alwaysShowTransition by bool(true)
    var skipRead by bool(false)
    var skipFiltered by bool(true)
    var skipDuplicates by bool(false)
    var preloadPages by int(4)
    // Reader: paged
    var scaleType by enum(ScaleType.FIT_SCREEN)
    var tapZonesPaged by enum(TapZones.DEFAULT)
    var tapInvertPaged by enum(TapInvert.NONE)
    var cropPaged by bool(false)
    var rotateWide by bool(false)
    var zoomWideLandscape by bool(false)
    // Reader: long strip
    var tapZonesStrip by enum(TapZones.DEFAULT)
    var tapInvertStrip by enum(TapInvert.NONE)
    var cropStrip by bool(false)
    var sidePadding by int(0)
    var doubleTapZoom by bool(true)
    var disableZoomOut by bool(false)
    var autoScroll by bool(false)
    var autoScrollSeconds by int(8)
    // Reader: controls
    var longTapMenu by bool(true)
    var volumeKeys by bool(false)
    var volumeKeysInverted by bool(false)
    var showTapOverlay by bool(true)
    // Reader: colour filter
    var customBrightness by bool(false)
    var brightness by int(0)            // -75..100
    var colorFilter by bool(false)
    var colorFilterArgb by int(0x40FF9800)
    var colorFilterBlend by enum(FilterBlend.DEFAULT)
    var grayscale by bool(false)
    var invertColors by bool(false)
    // Library
    var display by enum(LibraryDisplay.COMPACT)
    var columns by int(3)
    var sort by enum(LibrarySort.TITLE)
    var sortAscending by bool(true)
    var filterDownloaded by enum(TriFilter.OFF)
    var filterUnread by enum(TriFilter.OFF)
    var filterStarted by enum(TriFilter.OFF)
    var filterBookmarked by enum(TriFilter.OFF)
    var filterCompleted by enum(TriFilter.OFF)
    var unreadBadge by bool(true)
    var downloadBadge by bool(false)
    var showContinue by bool(true)
    var defaultCategory by int(-1)       // -1 = always ask
    var updateHours by int(0)            // 0 = manual
    var updateWifiOnly by bool(true)
    var skipCompletedUpdates by bool(true)
    var skipUnreadUpdates by bool(false)
    var skipUnstartedUpdates by bool(false)
    var updateNotify by bool(true)
    // Chapters
    var chaptersDescending by bool(true)
    var markDuplicateRead by bool(false)
    // Downloads
    var downloadWifiOnly by bool(true)
    var parallelPages by int(3)
    var downloadNewChapters by bool(false)
    var deleteAfterRead by bool(false)
    var keepBookmarked by bool(true)
    var downloadAhead by int(0)
    // Browse
    var languages by strings()
    var pinnedSources by strings()
    var disabledSources by strings()
    var showNsfw by bool(false)
    var hideInLibrary by bool(false)
    var browseList by bool(false)
    var incognito by bool(false)
}
