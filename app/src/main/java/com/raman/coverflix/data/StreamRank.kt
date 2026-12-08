package com.raman.coverflix.data

import android.media.MediaCodecList
import android.os.Build
import java.util.concurrent.ConcurrentHashMap

/** What the user asked of the ranker (Settings → Sources → Playback). */
data class RankOpts(
    /** Highest resolution to prefer (2160 / 1080 / 720 / 480); 0 = no cap, best available. */
    val maxQuality: Int = 0,
    val allowTorrent: Boolean = true
)

/**
 * Scores every stream so the list is ordered by "what will actually play best here", not just by resolution:
 * a direct 1080p link that starts instantly beats a 4K torrent with three seeders, a CAM never wins, a codec this
 * phone can't decode in hardware is demoted, and sources that have been failing lately sink.
 */
object StreamRank {
    private class Info(
        val sizeGb: Double, val seeds: Int, val hdr: Boolean, val dv: Boolean, val hevc: Boolean, val av1: Boolean,
        val avc: Boolean, val cam: Boolean, val debrid: Boolean, val hls: Boolean, val remux: Boolean,
        val multi: Boolean, val web: Boolean
    )

    private val sizeRx = Regex("""(\d+(?:\.\d+)?)\s?(GB|MB|GiB|MiB)""", RegexOption.IGNORE_CASE)
    private val seedRx = Regex("""(?:👤|seeders?\s*:?|seeds?\s*:?)\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val camRx = Regex("""\b(cam|hdcam|camrip|ts|hdts|telesync|telecine|tc|scr|screener|workprint|sample)\b""", RegexOption.IGNORE_CASE)
    private val dvRx = Regex("""dolby[\s.-]?vision|\bDV\b|\bDoVi\b""", RegexOption.IGNORE_CASE)
    private val hdrRx = Regex("""\bHDR""", RegexOption.IGNORE_CASE)
    private val hevcRx = Regex("""HEVC|x265|H\.?265""", RegexOption.IGNORE_CASE)
    private val av1Rx = Regex("""\bAV1\b""", RegexOption.IGNORE_CASE)
    private val avcRx = Regex("""\bAVC\b|x264|H\.?264""", RegexOption.IGNORE_CASE)
    private val debridRx = Regex("""\[(?:RD|AD|PM|TB|DL|OC|ED)\+?]|⚡|\bcached\b""", RegexOption.IGNORE_CASE)
    private val remuxRx = Regex("""remux""", RegexOption.IGNORE_CASE)
    private val multiRx = Regex("""multi[\s.-]?(audio|sub)|dual[\s.-]?audio""", RegexOption.IGNORE_CASE)
    private val webRx = Regex("""web-?dl|webrip""", RegexOption.IGNORE_CASE)

    private val infoCache = ConcurrentHashMap<String, Info>()

    private fun info(s: Stream): Info = infoCache.getOrPut(s.url) {
        val t = "${s.name}\n${s.title}"
        val size = sizeRx.find(t)?.let {
            val v = it.groupValues[1].toDoubleOrNull() ?: 0.0
            if (it.groupValues[2].startsWith("M", true)) v / 1024.0 else v
        } ?: 0.0
        Info(
            sizeGb = size,
            seeds = seedRx.find(t)?.groupValues?.get(1)?.toIntOrNull() ?: -1,
            hdr = hdrRx.containsMatchIn(t), dv = dvRx.containsMatchIn(t), hevc = hevcRx.containsMatchIn(t),
            av1 = av1Rx.containsMatchIn(t), avc = avcRx.containsMatchIn(t), cam = camRx.containsMatchIn(t),
            debrid = debridRx.containsMatchIn(t),
            hls = s.url.substringBefore('?').contains(".m3u8", true) || t.contains("HLS"),
            remux = remuxRx.containsMatchIn(t), multi = multiRx.containsMatchIn(t), web = webRx.containsMatchIn(t)
        )
    }

    private fun hasHardwareDecoder(mime: String): Boolean = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { c ->
            !c.isEncoder && c.supportedTypes.any { it.equals(mime, true) } &&
                (Build.VERSION.SDK_INT < 29 || c.isHardwareAccelerated)
        }
    }.getOrDefault(true)

    private val hwHevc: Boolean by lazy { hasHardwareDecoder("video/hevc") }
    private val hwAv1: Boolean by lazy { hasHardwareDecoder("video/av01") }

    private fun qualityPts(q: Int): Int = when {
        q >= 2160 -> 40
        q >= 1440 -> 36
        q >= 1080 -> 32
        q >= 720 -> 22
        q >= 480 -> 12
        q > 0 -> 4
        else -> 14 // unknown: assume something watchable rather than the worst
    }

    /** Resolution used for scoring: above the user's cap a stream is worth less than one at the cap. */
    private fun cappedPts(q: Int, cap: Int): Int =
        if (cap > 0 && q > cap) qualityPts(cap) - 8 else qualityPts(q)

    fun score(s: Stream, o: RankOpts): Int {
        if (s.external) return -1_000_000
        val i = info(s)
        var p = cappedPts(if (s.quality > 0) s.quality else if (i.hls) 720 else 0, o.maxQuality)

        if (s.torrent) {
            // Torrents start slower and depend on peers: worth it only when the swarm is healthy.
            p += 20
            p += if (i.seeds >= 0) minOf(i.seeds, 180) / 6 else 6
            if (i.seeds in 0..2) p -= 40
            if (!o.allowTorrent) p -= 500
        } else {
            p += if (i.hls) 56 else 60 // HLS adapts to the connection, progressive starts instantly
        }

        // Things that make a stream a poor choice.
        if (i.cam) p -= 400
        if (i.remux || i.sizeGb > 30) p -= 14
        else if (i.sizeGb > 12 && s.quality in 1..1080) p -= 8
        if (i.av1 && !hwAv1) p -= 30
        if (i.hevc && !hwHevc) p -= 15
        if (i.dv) p -= 5 else if (i.hdr) p -= 2

        // Small bonuses.
        if (i.avc) p += 4
        if (i.debrid) p += 6
        if (i.multi) p += 2
        if (i.web) p += 1

        // What this device has seen from the source.
        val h = SourceHealth.record(s.addon)
        p += minOf(h.plays, 5) * 2
        p -= minOf(h.playFails, 4) * 10
        p -= when { h.avgMs > 8_000 -> 6; h.avgMs > 4_000 -> 3; else -> 0 }
        if (SourceHealth.isSkippable(s.addon)) p -= 120
        if (SourceHealth.isBad(s.url)) p -= 1_000
        return p
    }

    /** [list] best-first. Stable: equal scores keep the order they arrived in (fastest source first). */
    fun rank(list: List<Stream>, o: RankOpts): List<Stream> =
        list.map { it to score(it, o) }.sortedByDescending { it.second }.map { it.first }

    /** True when [s] is so clearly the right pick that waiting for more sources would only make playback start later. */
    fun isGood(s: Stream, o: RankOpts): Boolean {
        if (s.external || s.torrent || SourceHealth.isBad(s.url) || SourceHealth.isSkippable(s.addon)) return false
        if (info(s).cam) return false
        val target = if (o.maxQuality > 0) minOf(o.maxQuality, 1080) else 1080
        return s.quality >= target || (s.quality == 0 && info(s).hls && target <= 1080)
    }

    fun isCam(s: Stream): Boolean = info(s).cam

    /** Seeders parsed from the addon's text, -1 when it doesn't say. */
    fun seeders(s: Stream): Int = info(s).seeds

    /** "btih" hash of a magnet link, lower-cased; null for anything else. Used to merge the same torrent from two addons. */
    fun hashOf(url: String): String? =
        Regex("btih:([0-9a-zA-Z]{32,40})", RegexOption.IGNORE_CASE).find(url)?.groupValues?.get(1)?.lowercase()
}
