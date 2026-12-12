package com.raman.coverflix.data

/**
 * Built-in API keys for online subtitles. [OpenSubtitles] tries them one after another: when a key is rejected or has
 * used up its quota it moves on to the next. A key supplied at build time (OPENSUBTITLES_API_KEY) is tried first.
 */
internal object OpenSubtitlesKeys {
    val ALL: List<String> = listOf(
        "f9wGIFAKsW0aegiIE7L1I1WJuQYsCA5Y",
        "wacgn80dDk8d54nmhTOUSEW67rz4AumW",
        "HNDfp7GAEj337IkpIuMgJZUQmZxiAuKK",
        "DyGrUnHk2tPbCcYlhf9OmvrqgOyHgs90",
        "8zDJM6W8l3ZbD3CmDBqzt9Tt2WwZcuMh",
        "CrTuyc1MSrhL9H9CeJeHSy2cX02JV7Ft"
    )
}
