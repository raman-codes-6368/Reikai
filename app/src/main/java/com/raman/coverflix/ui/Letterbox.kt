package com.raman.coverflix.ui

import android.graphics.Bitmap
import android.view.TextureView
import kotlin.math.abs

/**
 * Finds the black bars baked into some trailers (a 2.39:1 film inside a 16:9 frame) so the hero can zoom them away,
 *. A few frames from the first fifth of the trailer are sampled at a tiny size; when the same bar
 * height shows up several samples in a row, the video is scaled up by 1 / (1 − 2·bar).
 */
object Letterbox {
    const val SAMPLE_INTERVAL_MS = 400L
    const val SAMPLE_WIDTH = 64
    const val SAMPLE_HEIGHT = 120
    private const val SAMPLE_WINDOW = 0.2f
    private const val DARK_LUMA = 40
    private const val BRIGHT_TOLERANCE = 0.03f
    private const val MIN_BAR = 0.03f
    private const val MAX_BAR = 0.2f
    private const val EDGE_PADDING = 0.01f

    /** Bar height as a fraction of the frame; 0 = none worth cropping, null = unclear (e.g. a fade to black). */
    fun detectBar(pixels: IntArray, width: Int, height: Int): Float? {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return null
        val top = (0 until height).firstOrNull { !darkRow(pixels, width, it) } ?: return null
        val bottom = (height - 1 downTo 0).first { !darkRow(pixels, width, it) }
        val bar = minOf(top, height - 1 - bottom).toFloat() / height
        return when {
            bar > MAX_BAR -> null
            bar < MIN_BAR -> 0f
            else -> bar + EDGE_PADDING
        }
    }

    fun windowOver(positionMs: Long, durationMs: Long) = durationMs > 0 && positionMs >= durationMs * SAMPLE_WINDOW

    fun zoomFor(bar: Float) = if (bar <= 0f) 1f else 1f / (1f - 2f * bar)

    private fun darkRow(pixels: IntArray, width: Int, row: Int): Boolean {
        val allowed = (width * BRIGHT_TOLERANCE).toInt()
        var bright = 0
        for (x in 0 until width) {
            val c = pixels[row * width + x]
            val luma = (((c shr 16) and 0xFF) * 299 + ((c shr 8) and 0xFF) * 587 + (c and 0xFF) * 114) / 1000
            if (luma > DARK_LUMA && ++bright > allowed) return false
        }
        return true
    }

    /** Needs [STABLE] similar readings in a row before it commits to a zoom, so one odd frame can't crop the picture. */
    class Tracker {
        private var bar: Float? = null
        private var streak = 0

        fun onSample(sample: Float): Float? {
            val current = bar
            if (current != null && abs(sample - current) <= TOLERANCE) { streak++; bar = minOf(current, sample) }
            else { streak = 1; bar = sample }
            val stable = bar ?: return null
            return if (streak < STABLE || stable <= 0f) null else zoomFor(stable)
        }

        private companion object { const val STABLE = 4; const val TOLERANCE = 0.015f }
    }

    class Sampler {
        private val bitmap = Bitmap.createBitmap(SAMPLE_WIDTH, SAMPLE_HEIGHT, Bitmap.Config.ARGB_8888)
        private val pixels = IntArray(SAMPLE_WIDTH * SAMPLE_HEIGHT)

        fun sample(view: TextureView): Float? {
            if (!view.isAvailable) return null
            view.getBitmap(bitmap)
            bitmap.getPixels(pixels, 0, SAMPLE_WIDTH, 0, 0, SAMPLE_WIDTH, SAMPLE_HEIGHT)
            return detectBar(pixels, SAMPLE_WIDTH, SAMPLE_HEIGHT)
        }

        fun release() = bitmap.recycle()
    }
}
