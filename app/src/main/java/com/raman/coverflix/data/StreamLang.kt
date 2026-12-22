package com.raman.coverflix.data

/** Audio language the viewer asked for. Stream results carry no language field, so it is read from their text. */
enum class StreamLang(val label: String, val code: String, pattern: String) {
    ANY("Any language", "", ""),
    ENGLISH("English", "en", "english|eng|🇬🇧|🇺🇸"),
    HINDI("Hindi", "hi", "hindi|hin|हिन्दी|हिंदी"),
    TAMIL("Tamil", "ta", "tamil|tam"),
    TELUGU("Telugu", "te", "telugu|tel"),
    MALAYALAM("Malayalam", "ml", "malayalam"),
    KANNADA("Kannada", "kn", "kannada"),
    BENGALI("Bengali", "bn", "bengali|bangla"),
    JAPANESE("Japanese", "ja", "japanese|jpn|jap|🇯🇵"),
    KOREAN("Korean", "ko", "korean|kor|🇰🇷"),
    CHINESE("Chinese", "zh", "chinese|mandarin|chi|🇨🇳"),
    SPANISH("Spanish", "es", "spanish|español|espanol|latino|castellano|spa|🇪🇸|🇲🇽"),
    FRENCH("French", "fr", "french|français|francais|vff|truefrench|fre|🇫🇷"),
    GERMAN("German", "de", "german|deutsch|ger|🇩🇪"),
    /** Anime only. */
    SUBBED("Subbed", "sub", ""),
    DUBBED("Dubbed", "dub", "");

    /** Audio track the player should prefer; blank = leave it to the stream. */
    val audio: String get() = when (this) { SUBBED -> "ja"; DUBBED -> "en"; else -> code }

    private val rx = Regex("(?<![\\p{L}])(?:$pattern)(?![\\p{L}])", RegexOption.IGNORE_CASE)

    /** True when the stream says it has this audio. Subtitle mentions and the show's own name don't count. */
    fun matches(s: Stream, titleName: String?, anime: Boolean = false): Boolean =
        this == ANY || matchesWith(s, nameRegex(titleName), anime)

    /**
     * The same check for one title, reusable across a whole list: the show-name pattern is compiled once here instead of
     * once per stream (a 300-stream list re-sorted on every source answer used to compile it 300 times each time).
     */
    fun matcher(titleName: String?, anime: Boolean = false): (Stream) -> Boolean {
        if (this == ANY) return { true }
        val nameRx = nameRegex(titleName)
        return { s -> matchesWith(s, nameRx, anime) }
    }

    private fun matchesWith(s: Stream, nameRx: Regex?, anime: Boolean): Boolean {
        var t = "${s.name}\n${s.title}"
        if (nameRx != null) t = t.replace(nameRx, " ")
        // Most anime releases without a dub tag are Japanese audio with subtitles.
        if (this == DUBBED) return dubRx.containsMatchIn(t)
        if (this == SUBBED) return !dubRx.containsMatchIn(t) || subRx.containsMatchIn(t)
        if (anime) {
            // Anime audio choices are languages now: Japanese is the original track, an untagged release is Japanese with subs,
            // and a plain "dub" tag means the English dub.
            val tagged = rx.containsMatchIn(t.replace(subsRx, " "))
            if (this == JAPANESE) return tagged || !dubRx.containsMatchIn(t) || subRx.containsMatchIn(t)
            if (this == ENGLISH) return tagged || dubRx.containsMatchIn(t)
            return tagged
        }
        t = t.replace(subsRx, " ")
        return rx.containsMatchIn(t)
    }

    companion object {
        private val dubRx = Regex("(?<![\\p{L}])(?:dub|dubbed|(?:dual|multi)[ ._-]?audio)(?![\\p{L}])", RegexOption.IGNORE_CASE)
        private val subRx = Regex("(?<![\\p{L}])(?:e?subs?|subbed|softsubs?|hardsubs?|(?:dual|multi)[ ._-]?audio)(?![\\p{L}])", RegexOption.IGNORE_CASE)

        private val subsRx = Regex(
            "(?:\\b(?:english|eng|multi)[ ._-]*)?\\be?subs?(?:titles?|bed)?\\b(?:\\s*:[^\\n|\\]\\)]*)?|\\b\\p{L}+[ ._-]+sub(?:s|bed|titles?)?\\b",
            RegexOption.IGNORE_CASE
        )

        private val nonWordRx = Regex("[^\\p{L}\\p{N}]+")

        private fun nameRegex(titleName: String?): Regex? {
            if (titleName.isNullOrBlank()) return null
            val words = titleName.split(nonWordRx).filter { it.isNotEmpty() }
            if (words.isEmpty()) return null
            return Regex(words.joinToString("[^\\p{L}\\p{N}]+") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
        }

        fun of(code: String): StreamLang = entries.firstOrNull { it.code == code } ?: ANY
    }
}
