package com.raman.coverflix.ui

import android.content.Context
import com.raman.coverflix.data.PlaybackNet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest

/**
 * Subtitle delay. ExoPlayer cannot offset subtitles, so a subtitle file that loads from the web is fetched once, every cue
 * time in it is moved by the delay (+ = later), and the retimed copy is what the player loads. SubRip, WebVTT and
 * SubStation (ASS/SSA) files can be retimed; subtitles muxed into the video file itself cannot.
 */
internal object SubtitleShift {
    private enum class Kind { SRT, VTT, ASS }

    private val srtTime = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")
    private val vttTime = Regex("""(?:(\d{1,3}):)?(\d{2}):(\d{2})\.(\d{3})""")
    private val assTime = Regex("""^\s*(\d+):(\d{2}):(\d{2})[.:](\d{1,2})\s*$""")

    /** The retimed copy of [url] (cached on disk), or null when it can't be fetched or isn't a format we can retime. */
    suspend fun shifted(context: Context, url: String, delayMs: Long, headers: Map<String, String> = emptyMap()): File? =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "sub_shift").apply { mkdirs() }
                val id = hash(url)
                val raw = File(dir, "$id.src")
                if (!raw.exists() || raw.length() == 0L) {
                    val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
                    val bytes = PlaybackNet.client.newCall(req).execute().use { r ->
                        if (r.isSuccessful) r.body?.bytes() else null
                    } ?: return@runCatching null
                    raw.writeBytes(bytes)
                }
                val text = decode(raw.readBytes())
                val kind = kindOf(url, text) ?: return@runCatching null
                val ext = when (kind) { Kind.SRT -> "srt"; Kind.VTT -> "vtt"; Kind.ASS -> "ass" }
                val out = File(dir, "${id}_$delayMs.$ext")
                out.writeText(shift(text, kind, delayMs), Charsets.UTF_8)
                // Older retimings of the same file are no longer needed.
                dir.listFiles { f -> f.name.startsWith("${id}_") && f.name != out.name }?.forEach { it.delete() }
                out
            }.getOrNull()
        }

    private fun hash(s: String): String =
        MessageDigest.getInstance("MD5").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    private fun decode(raw: ByteArray): String {
        val bytes = if (raw.size >= 3 && raw[0] == 0xEF.toByte() && raw[1] == 0xBB.toByte() && raw[2] == 0xBF.toByte()) raw.copyOfRange(3, raw.size) else raw
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            String(bytes, Charsets.ISO_8859_1)
        }
    }

    private fun kindOf(url: String, text: String): Kind? {
        val path = url.substringBefore('?').lowercase()
        return when {
            text.trimStart().startsWith("WEBVTT") || path.endsWith(".vtt") -> Kind.VTT
            text.contains("[Script Info]", ignoreCase = true) || path.endsWith(".ass") || path.endsWith(".ssa") -> Kind.ASS
            text.contains("-->") -> Kind.SRT
            else -> null
        }
    }

    private fun shift(text: String, kind: Kind, delayMs: Long): String = when (kind) {
        Kind.SRT -> shiftArrows(text, srtTime, delayMs, comma = true)
        Kind.VTT -> shiftArrows(text, vttTime, delayMs, comma = false)
        Kind.ASS -> shiftAss(text, delayMs)
    }

    /** SubRip / WebVTT: only the "start --> end" lines carry times. */
    private fun shiftArrows(text: String, rx: Regex, delayMs: Long, comma: Boolean): String =
        text.lines().joinToString("\n") { line ->
            if (!line.contains("-->")) line
            else rx.replace(line) { m ->
                val h = m.groupValues[1].toIntOrNull() ?: 0
                val ms = (((h * 60L + m.groupValues[2].toInt()) * 60L + m.groupValues[3].toInt()) * 1000L +
                        m.groupValues[4].padEnd(3, '0').take(3).toInt() + delayMs).coerceAtLeast(0L)
                clock(ms, comma)
            }
        }

    private fun clock(ms: Long, comma: Boolean): String {
        val h = ms / 3_600_000L; val m = ms / 60_000L % 60L; val s = ms / 1000L % 60L; val f = ms % 1000L
        return "%02d:%02d:%02d%s%03d".format(h, m, s, if (comma) "," else ".", f)
    }

    /** SubStation: the Start and End columns of every Dialogue / Comment line (column order comes from the Format line). */
    private fun shiftAss(text: String, delayMs: Long): String {
        var columns = 10
        var startIdx = 1
        var endIdx = 2
        return text.lines().joinToString("\n") { line ->
            val t = line.trimStart()
            when {
                t.startsWith("Format:", ignoreCase = true) -> {
                    val names = t.substringAfter(':').split(',').map { it.trim().lowercase() }
                    if ("start" in names && "end" in names) { columns = names.size; startIdx = names.indexOf("start"); endIdx = names.indexOf("end") }
                    line
                }
                t.startsWith("Dialogue:", ignoreCase = true) || t.startsWith("Comment:", ignoreCase = true) -> {
                    val head = t.substringBefore(':') + ": "
                    val parts = t.substringAfter(':').trimStart().split(',', limit = columns).toMutableList()
                    if (parts.size > maxOf(startIdx, endIdx)) {
                        parts[startIdx] = assClock(parts[startIdx], delayMs)
                        parts[endIdx] = assClock(parts[endIdx], delayMs)
                        head + parts.joinToString(",")
                    } else line
                }
                else -> line
            }
        }
    }

    private fun assClock(field: String, delayMs: Long): String {
        val m = assTime.find(field) ?: return field
        val cs = m.groupValues[4].let { if (it.length == 1) it.toInt() * 10 else it.toInt() }
        val ms = (((m.groupValues[1].toLong() * 60L + m.groupValues[2].toInt()) * 60L + m.groupValues[3].toInt()) * 1000L + cs * 10L + delayMs).coerceAtLeast(0L)
        val h = ms / 3_600_000L; val mi = ms / 60_000L % 60L; val s = ms / 1000L % 60L; val c = ms % 1000L / 10L
        return "%d:%02d:%02d.%02d".format(h, mi, s, c)
    }
}
