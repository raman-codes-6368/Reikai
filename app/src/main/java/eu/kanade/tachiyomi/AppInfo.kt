package eu.kanade.tachiyomi

import com.raman.coverflix.BuildConfig

/** Part of the extension API: some sources read the host app's version. */
@Suppress("Unused")
object AppInfo {
    fun getVersionCode(): Int = BuildConfig.VERSION_CODE
    fun getVersionName(): String = BuildConfig.VERSION_NAME
}
