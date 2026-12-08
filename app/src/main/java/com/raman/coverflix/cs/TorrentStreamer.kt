package com.raman.coverflix.cs

import android.content.Context
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.libtorrent4j.Priority
import org.libtorrent4j.SessionManager
import org.libtorrent4j.TorrentFlags
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.URL

/** Progress shown while a torrent warms up ("Finding peers" -> "Buffering"). */
data class TorrentState(val stage: String, val progress: Double = 0.0, val peers: Int = 0, val speedBps: Long = 0)

/**
 * Streams a magnet link by downloading pieces in playback order and serving the chosen video file over a loopback HTTP
 * server with Range support, so ExoPlayer can play and seek it like any other URL. One torrent at a time; everything
 * downloaded is deleted again when playback stops.
 */
object TorrentStreamer {
    private var session: SessionManager? = null
    private var handle: TorrentHandle? = null
    private var server: Server? = null
    @Volatile private var stopped = true
    @Volatile private var cacheDir: File? = null

    /** Starts [magnet] and returns the local URL once the head of the file is buffered. */
    suspend fun start(context: Context, magnet: String, fileIdx: Int?, onState: (TorrentState) -> Unit): String =
        withContext(Dispatchers.IO) {
            stop()
            stopped = false
            val saveDir = File(context.applicationContext.cacheDir, "torrents").apply { mkdirs() }
            cacheDir = saveDir
            try {
                onState(TorrentState("finding"))
                val s = SessionManager().also { it.start() }
                session = s
                val ti: TorrentInfo = if (magnet.startsWith("magnet:", true)) {
                    TorrentInfo(s.fetchMagnet(magnet, 45, saveDir) ?: throw IllegalStateException("No peers answered for this torrent"))
                } else TorrentInfo(URL(magnet).readBytes())
                s.download(ti, saveDir)

                var h: TorrentHandle? = null
                val until = System.currentTimeMillis() + 15_000
                while ((h == null || !h.isValid) && System.currentTimeMillis() < until && !stopped) {
                    h = s.find(ti.infoHash())
                    if (h == null || !h.isValid) delay(200)
                }
                val th = h?.takeIf { it.isValid } ?: throw IllegalStateException("Torrent didn’t start")
                handle = th
                th.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD)

                val files = ti.files()
                val index = TorrentFileSelection.select(files.numFiles(), fileIdx, { files.fileSize(it) }, { files.fileName(it) })
                for (i in 0 until files.numFiles()) th.filePriority(i, if (i == index) Priority.DEFAULT else Priority.IGNORE)

                val pieceLen = ti.pieceLength().toLong()
                val offset = files.fileOffset(index)
                val size = files.fileSize(index)
                val full = File(saveDir, files.filePath(index))
                val first = (offset / pieceLen).toInt()
                val last = ((offset + size - 1) / pieceLen).toInt()

                // Head first so playback starts fast; tail too, because MKV cues / the MP4 moov atom live there and
                // the player reads them right after opening.
                val head = minOf(8, last - first + 1)
                for (p in first until first + head) { th.piecePriority(p, Priority.TOP_PRIORITY); th.setPieceDeadline(p, 2000 + (p - first) * 400) }
                val tail = minOf(4, last - first + 1)
                for (p in (last - tail + 1)..last) if (p >= first) { th.piecePriority(p, Priority.TOP_PRIORITY); th.setPieceDeadline(p, 3000) }

                val deadline = System.currentTimeMillis() + 60_000
                while (!th.havePiece(first) && System.currentTimeMillis() < deadline && !stopped) {
                    val st = th.status()
                    onState(TorrentState("buffering", st.progress().toDouble(), st.numPeers(), st.downloadRate().toLong()))
                    delay(400)
                }
                if (stopped) throw CancellationException("stopped")
                if (!th.havePiece(first)) throw IllegalStateException("Not enough peers to start this torrent")

                val srv = Server(th, full, offset, size, pieceLen, last)
                srv.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true)
                server = srv
                onState(TorrentState("ready", peers = th.status().numPeers()))
                "http://127.0.0.1:${srv.listeningPort}/stream"
            } catch (e: Throwable) {
                stop()
                throw e
            }
        }

    /** Live numbers for the buffering overlay; null when nothing is running. */
    fun state(): TorrentState? = runCatching {
        val st = handle?.takeIf { it.isValid }?.status() ?: return null
        TorrentState("ready", st.progress().toDouble(), st.numPeers(), st.downloadRate().toLong())
    }.getOrNull()

    fun stop() {
        stopped = true
        runCatching { server?.stop() }
        server = null
        runCatching { val s = session; val h = handle; if (s != null && h != null) s.remove(h) }
        runCatching { session?.stop() }
        runCatching { cacheDir?.deleteRecursively() }
        handle = null
        session = null
    }

    private class Server(
        private val h: TorrentHandle, private val file: File, private val fileOffset: Long,
        private val fileSize: Long, private val pieceLen: Long, private val lastPiece: Int
    ) : NanoHTTPD("127.0.0.1", 0) {
        override fun serve(session: IHTTPSession): Response {
            val range = session.headers["range"]
            var start = 0L
            var end = fileSize - 1
            if (range != null && range.startsWith("bytes=")) {
                val spec = range.substring(6).split("-")
                start = spec.getOrNull(0)?.toLongOrNull() ?: 0L
                end = spec.getOrNull(1)?.toLongOrNull() ?: (fileSize - 1)
            }
            if (start < 0) start = 0
            if (end >= fileSize) end = fileSize - 1
            val status = if (range != null) Response.Status.PARTIAL_CONTENT else Response.Status.OK
            val res = newFixedLengthResponse(status, "video/mp4", PieceStream(start, end), end - start + 1)
            res.addHeader("Accept-Ranges", "bytes")
            if (range != null) res.addHeader("Content-Range", "bytes $start-$end/$fileSize")
            return res
        }

        /** Blocks per piece until the bytes being read have been downloaded; a seek jumps the queue. */
        private inner class PieceStream(start: Long, private val end: Long) : InputStream() {
            private var pos = start
            @Volatile private var closed = false
            private val raf = RandomAccessFile(file, "r")

            private fun ensure(at: Long) {
                val piece = ((fileOffset + at) / pieceLen).toInt()
                if (h.havePiece(piece)) return
                for (p in piece..minOf(piece + 6, lastPiece)) { h.piecePriority(p, Priority.TOP_PRIORITY); h.setPieceDeadline(p, 500 + (p - piece) * 350) }
                while (!stopped && !closed && !h.havePiece(piece)) Thread.sleep(120)
            }

            override fun read(): Int {
                if (pos > end || closed) return -1
                ensure(pos)
                if (closed) return -1
                raf.seek(pos)
                val b = raf.read()
                if (b >= 0) pos++
                return b
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos > end || closed) return -1
                ensure(pos)
                if (closed) return -1
                val pieceEnd = ((fileOffset + pos) / pieceLen + 1) * pieceLen - fileOffset
                val n = minOf(len.toLong(), pieceEnd - pos, end - pos + 1).toInt().coerceAtLeast(1)
                raf.seek(pos)
                val r = raf.read(b, off, n)
                if (r > 0) pos += r
                return r
            }

            override fun close() { closed = true; runCatching { raf.close() } }
        }
    }
}
