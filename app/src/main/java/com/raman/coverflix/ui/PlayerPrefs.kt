package com.raman.coverflix.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The viewer's player choices (device-wide), edited in Settings → Player. */
object PlayerPrefs {
    private var sp: SharedPreferences? = null

    var speed by mutableStateOf(1f)
        private set
    /** 0 = fit, 1 = zoom, 2 = stretch. */
    var aspect by mutableStateOf(0)
        private set
    var subtitleSize by mutableStateOf(0.0533f)
        private set
    var seekSeconds by mutableStateOf(10)
        private set
    /** Length of the intro-skip button, 0 = hidden. */
    var skipSeconds by mutableStateOf(85)
        private set
    var hideAfterMs by mutableStateOf(3500)
        private set
    var pauseInfo by mutableStateOf(true)
        private set
    var autoNext by mutableStateOf(true)
        private set
    var swipeLevels by mutableStateOf(true)
        private set
    var swipeSeek by mutableStateOf(true)
        private set
    var doubleTapSeek by mutableStateOf(true)
        private set
    var holdSpeed by mutableStateOf(true)
        private set
    /** Episode browser as a panel on the right instead of a centred dialog. */
    var episodesSidePanel by mutableStateOf(false)
        private set

    /** Subtitle look. [subColor] is ARGB; [subBg] 0 = none, 1 = soft box, 2 = solid box; [subEdge] 0 none, 1 outline, 2 shadow, 3 raised. */
    var subColor by mutableStateOf(0xFFFFFFFF.toInt())
        private set
    var subBg by mutableStateOf(0)
        private set
    var subEdge by mutableStateOf(1)
        private set
    var subBold by mutableStateOf(false)
        private set
    /** Distance of the subtitles from the bottom edge, as a fraction of the video height. */
    var subPos by mutableStateOf(0.08f)
        private set
    /** Shrink into a floating window when the app is left while a video plays. */
    var autoPip by mutableStateOf(true)
        private set

    /** Package of the video app the external-player button opens straight away; blank = ask each time. */
    var externalPlayer by mutableStateOf("")
        private set

    fun init(c: Context) {
        val p = c.applicationContext.getSharedPreferences("coverflix_player", Context.MODE_PRIVATE)
        sp = p
        speed = p.getFloat("speed", 1f)
        aspect = p.getInt("aspect", 0)
        subtitleSize = p.getFloat("sub_size", 0.0533f)
        seekSeconds = p.getInt("seek", 10)
        skipSeconds = p.getInt("skip", 85)
        hideAfterMs = p.getInt("hide", 3500)
        pauseInfo = p.getBoolean("pause_info", true)
        autoNext = p.getBoolean("auto_next", true)
        swipeLevels = p.getBoolean("swipe_levels", true)
        swipeSeek = p.getBoolean("swipe_seek", true)
        doubleTapSeek = p.getBoolean("double_tap", true)
        holdSpeed = p.getBoolean("hold_speed", true)
        episodesSidePanel = p.getBoolean("episodes_side", false)
        externalPlayer = p.getString("external_player", "") ?: ""
        subColor = p.getInt("sub_color", 0xFFFFFFFF.toInt())
        subBg = p.getInt("sub_bg", 0)
        subEdge = p.getInt("sub_edge", 1)
        subBold = p.getBoolean("sub_bold", false)
        subPos = p.getFloat("sub_pos", 0.08f)
        autoPip = p.getBoolean("auto_pip", true)
    }

    private fun save(block: SharedPreferences.Editor.() -> Unit) {
        sp?.edit()?.apply(block)?.apply()
    }

    fun updateSpeed(v: Float) { speed = v; save { putFloat("speed", v) } }
    fun updateAspect(v: Int) { aspect = v; save { putInt("aspect", v) } }
    fun updateSubtitleSize(v: Float) { subtitleSize = v; save { putFloat("sub_size", v) } }
    fun updateSeekSeconds(v: Int) { seekSeconds = v; save { putInt("seek", v) } }
    fun updateSkipSeconds(v: Int) { skipSeconds = v; save { putInt("skip", v) } }
    fun updateHideAfter(v: Int) { hideAfterMs = v; save { putInt("hide", v) } }
    fun updatePauseInfo(v: Boolean) { pauseInfo = v; save { putBoolean("pause_info", v) } }
    fun updateAutoNext(v: Boolean) { autoNext = v; save { putBoolean("auto_next", v) } }
    fun updateSwipeLevels(v: Boolean) { swipeLevels = v; save { putBoolean("swipe_levels", v) } }
    fun updateSwipeSeek(v: Boolean) { swipeSeek = v; save { putBoolean("swipe_seek", v) } }
    fun updateDoubleTapSeek(v: Boolean) { doubleTapSeek = v; save { putBoolean("double_tap", v) } }
    fun updateHoldSpeed(v: Boolean) { holdSpeed = v; save { putBoolean("hold_speed", v) } }
    fun updateExternalPlayer(v: String) { externalPlayer = v; save { putString("external_player", v) } }
    fun updateEpisodesSidePanel(v: Boolean) { episodesSidePanel = v; save { putBoolean("episodes_side", v) } }
    fun updateSubColor(v: Int) { subColor = v; save { putInt("sub_color", v) } }
    fun updateSubBg(v: Int) { subBg = v; save { putInt("sub_bg", v) } }
    fun updateSubEdge(v: Int) { subEdge = v; save { putInt("sub_edge", v) } }
    fun updateSubBold(v: Boolean) { subBold = v; save { putBoolean("sub_bold", v) } }
    fun updateSubPos(v: Float) { subPos = v; save { putFloat("sub_pos", v) } }
    fun updateAutoPip(v: Boolean) { autoPip = v; save { putBoolean("auto_pip", v) } }
    fun resetSubtitleStyle() {
        updateSubColor(0xFFFFFFFF.toInt()); updateSubBg(0); updateSubEdge(1); updateSubBold(false)
        updateSubPos(0.08f); updateSubtitleSize(0.0533f)
    }
}
