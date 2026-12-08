package com.raman.coverflix.data

/** Whether the active profile has unlocked 18+ content. Read by the TMDB / AniList queries (set by [AppData]). */
object AdultGate {
    @Volatile var allowed: Boolean = false
    val tmdbFlag: String get() = if (allowed) "true" else "false"
    /** AniList: when locked, ask only for non-adult media; when unlocked, don't filter. */
    val anilistArg: String get() = if (allowed) "" else "isAdult:false,"
}
