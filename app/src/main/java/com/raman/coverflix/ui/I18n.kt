package com.raman.coverflix.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * One language the app can be shown in. [tag] is a BCP-47 tag that is also the name of its dictionary,
 * `assets/i18n/<tag>.json`. [native] is the language's own name (never translated, so people can always find theirs).
 */
class AppLanguage(val tag: String, val native: String, val english: String, val rtl: Boolean = false)

/**
 * Every language that ships with a dictionary. To add one: drop `assets/i18n/<tag>.json` next to the others
 * (see tools/i18n/README.md) and add a line here.
 */
object AppLanguages {
    val all: List<AppLanguage> = listOf(
        AppLanguage("en", "English", "English"),
        AppLanguage("es", "Español", "Spanish"),
        AppLanguage("fr", "Français", "French"),
        AppLanguage("de", "Deutsch", "German"),
        AppLanguage("it", "Italiano", "Italian"),
        AppLanguage("pt-BR", "Português (Brasil)", "Portuguese (Brazil)"),
        AppLanguage("ru", "Русский", "Russian"),
        AppLanguage("tr", "Türkçe", "Turkish"),
        AppLanguage("ar", "العربية", "Arabic", rtl = true),
        AppLanguage("hi", "हिन्दी", "Hindi"),
        AppLanguage("id", "Bahasa Indonesia", "Indonesian"),
        AppLanguage("ja", "日本語", "Japanese"),
        AppLanguage("ko", "한국어", "Korean"),
        AppLanguage("zh-CN", "简体中文", "Chinese (Simplified)"),
        AppLanguage("vi", "Tiếng Việt", "Vietnamese"),
        AppLanguage("pl", "Polski", "Polish"),
        AppLanguage("nl", "Nederlands", "Dutch"),
    )

    fun find(tag: String): AppLanguage? = all.firstOrNull { it.tag.equals(tag, ignoreCase = true) }

    /** The shipped language that best matches [locale]; English when nothing does. */
    fun match(locale: Locale): AppLanguage {
        val lang = normalizeLang(locale.language)
        val region = locale.country
        if (lang == "zh") return find("zh-CN")!!   // Traditional Chinese is not shipped yet; Simplified is the closest
        find("$lang-$region")?.let { return it }
        all.firstOrNull { it.tag.substringBefore('-') == lang }?.let { return it }
        return all.first()
    }
}

/** Java still reports some languages under their pre-1989 ISO codes. */
private fun normalizeLang(l: String): String = when (l) { "in" -> "id"; "iw" -> "he"; "ji" -> "yi"; else -> l }

/**
 * The chosen app language. An empty [tag] means "follow the phone" (which on Android 13+ includes the per-app language
 * picked in system settings). [chosen] is false until the person has been asked once on first launch.
 */
object LangPrefs {
    private const val PREFS = "reikai_language_v1"
    private var sp: SharedPreferences? = null

    var tag by mutableStateOf("")
        private set
    var chosen by mutableStateOf(false)
        private set

    fun init(ctx: Context) {
        if (sp != null) return
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp = p
        tag = p.getString("tag", "") ?: ""
        chosen = p.getBoolean("chosen", false)
    }

    /** Remember the choice. The caller recreates the activity (see [applyLanguage]) when the language really changed. */
    fun set(ctx: Context, newTag: String) {
        init(ctx)
        tag = newTag
        chosen = true
        sp?.edit()?.putString("tag", newTag)?.putBoolean("chosen", true)?.apply()
    }

    /** The locale to force, or null to leave the phone's own in charge. */
    fun forcedLocale(): Locale? = if (tag.isBlank()) null else Locale.forLanguageTag(tag)
}

/** Wraps a base context so its resources, number / date formats and layout direction follow the chosen language. */
object Lang {
    fun wrap(base: Context): Context {
        LangPrefs.init(base)
        val forced = LangPrefs.forcedLocale()
        val ctx: Context
        if (forced != null) {
            Locale.setDefault(forced)
            val cfg = Configuration(base.resources.configuration)
            cfg.setLocale(forced)
            cfg.setLayoutDirection(forced)
            ctx = base.createConfigurationContext(cfg)
        } else {
            ctx = base
        }
        Tr.load(ctx, ctx.resources.configuration.locales.get(0) ?: Locale.getDefault())
        return ctx
    }

    /** Language the UI is in right now. */
    fun current(ctx: Context): AppLanguage =
        AppLanguages.match(ctx.resources.configuration.locales.get(0) ?: Locale.getDefault())
}

/** Save the choice and, if it changes what is on screen, restart the activity so every string reloads. */
fun applyLanguage(ctx: Context, newTag: String) {
    val before = Lang.current(ctx).tag
    LangPrefs.set(ctx, newTag)
    val after = (if (newTag.isBlank()) AppLanguages.match(android.content.res.Resources.getSystem().configuration.locales.get(0))
    else AppLanguages.find(newTag) ?: AppLanguages.all.first()).tag
    if (before != after) ctx.findActivity()?.recreate()
}

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/**
 * Runtime dictionary: English text in, the chosen language out. Every on-screen string goes through [Text] (see TrText.kt),
 * so anything that has an entry is translated no matter where it was written, and anything that does not simply stays
 * English. Entries can hold `{}` as a placeholder for a changing part ("{} installed").
 */
object Tr {
    @Volatile private var exact: Map<String, String> = emptyMap()
    @Volatile private var lower: Map<String, String> = emptyMap()
    @Volatile private var patterns: List<Pair<Regex, String>> = emptyList()
    @Volatile private var locale: Locale = Locale.ENGLISH
    private val cache = ConcurrentHashMap<String, String>()

    fun load(ctx: Context, loc: Locale) {
        cache.clear()
        locale = loc
        val lang = normalizeLang(loc.language)
        val candidates = buildList {
            add("$lang-${loc.country}")
            add(AppLanguages.match(loc).tag)
        }.distinct()
        var json: JSONObject? = null
        for (c in candidates) {
            if (c == "en" || c.startsWith("en-")) break
            json = runCatching {
                ctx.assets.open("i18n/$c.json").use { JSONObject(it.readBytes().toString(Charsets.UTF_8)) }
            }.getOrNull()
            if (json != null) break
        }
        if (json == null) { exact = emptyMap(); lower = emptyMap(); patterns = emptyList(); return }
        val e = HashMap<String, String>(json.length() * 2)
        val l = HashMap<String, String>(json.length() * 2)
        val p = ArrayList<Pair<Regex, String>>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = json.optString(k)
            if (v.isBlank()) continue
            if (k.contains("{}")) {
                val rx = k.split("{}").joinToString("(.+?)") { Regex.escape(it) }
                p += Regex("^$rx$") to v
            } else {
                e[k] = v
                l.putIfAbsent(k.lowercase(), v)
            }
        }
        exact = e; lower = l; patterns = p
    }

    fun t(s: String): String {
        val map = exact
        if (map.isEmpty() || s.length < 2) return s
        map[s]?.let { return it }
        cache[s]?.let { return it }
        val r = compute(s)
        if (cache.size > 6000) cache.clear()   // titles and other live data pass through here too; keep it bounded
        cache[s] = r
        return r
    }

    private fun compute(s: String): String {
        // ALL-CAPS section labels ("ABOUT") are the dictionary's "About" upper-cased by the UI.
        if (s == s.uppercase() && s.any { it.isLetter() }) {
            lower[s.lowercase()]?.let { return it.uppercase(locale) }
        }
        // "Continue watching · Netflix": translate each side of the dot.
        if (s.contains(" · ")) {
            val parts = s.split(" · ")
            val out = parts.map { exact[it] ?: it }
            if (out != parts) return out.joinToString(" · ")
        }
        if (s.length <= 140) {
            for ((rx, tpl) in patterns) {
                val m = rx.matchEntire(s) ?: continue
                var out = tpl
                for (i in 1 until m.groupValues.size) {
                    val part = m.groupValues[i]
                    out = out.replaceFirst("{}", exact[part] ?: part)
                }
                return out
            }
        }
        return s
    }
}

/** For strings that never pass through [Text], such as content descriptions and toasts. */
fun tr(s: String): String = Tr.t(s)
