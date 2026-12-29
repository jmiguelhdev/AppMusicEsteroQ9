package com.jmhsg.appmusicestero.util

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import com.jmhsg.appmusicestero.model.AmbientPalette
import com.jmhsg.appmusicestero.ui.theme.StereoAccentBlue
import com.jmhsg.appmusicestero.ui.theme.StereoAccentCyan
import com.jmhsg.appmusicestero.ui.theme.StereoAccentIndigo
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight, zero-dependency palette extractor for ambient car-stereo backgrounds.
 */
object ColorExtractor {

    fun extractPalette(bitmap: Bitmap?): AmbientPalette {
        if (bitmap == null || bitmap.isRecycled || bitmap.width == 0 || bitmap.height == 0) {
            return AmbientPalette(StereoAccentCyan, StereoAccentIndigo, StereoAccentBlue)
        }

        return try {
            val sampleSize = 16
            val scaled = Bitmap.createScaledBitmap(bitmap, sampleSize, sampleSize, false)
            val pixels = IntArray(sampleSize * sampleSize)
            scaled.getPixels(pixels, 0, sampleSize, 0, 0, sampleSize, sampleSize)
            if (scaled !== bitmap) scaled.recycle()

            val buckets = mutableMapOf<Int, MutableList<FloatArray>>()
            val hsv = FloatArray(3)
            for (pixel in pixels) {
                if (AndroidColor.alpha(pixel) < 180) continue
                AndroidColor.colorToHSV(pixel, hsv)
                val sat = hsv[1]
                val valB = hsv[2]
                // Skip near-black, near-white, or washed-out grays
                if (valB < 0.16f || (valB > 0.96f && sat < 0.12f)) continue
                val hueBucket = ((hsv[0] / 30f).toInt()) % 12
                buckets.getOrPut(hueBucket) { mutableListOf() }.add(hsv.copyOf())
            }

            if (buckets.isEmpty()) {
                return AmbientPalette(StereoAccentCyan, StereoAccentIndigo, StereoAccentBlue)
            }

            val ranked = buckets.entries
                .sortedByDescending { entry ->
                    val avgSat = entry.value.map { it[1] }.average().toFloat()
                    entry.value.size * (0.4f + avgSat)
                }

            val primary = buildVividColor(ranked[0].value, defaultColor = StereoAccentCyan)
            val secondary = if (ranked.size > 1) {
                buildVividColor(ranked[1].value, defaultColor = StereoAccentIndigo)
            } else {
                shiftHue(primary, 38f)
            }
            val tertiary = if (ranked.size > 2) {
                buildVividColor(ranked[2].value, defaultColor = StereoAccentBlue)
            } else {
                shiftHue(primary, -34f)
            }

            AmbientPalette(primary, secondary, tertiary)
        } catch (_: Throwable) {
            AmbientPalette(StereoAccentCyan, StereoAccentIndigo, StereoAccentBlue)
        }
    }

    private fun buildVividColor(samples: List<FloatArray>, defaultColor: Color): Color {
        if (samples.isEmpty()) return defaultColor
        val avgHue = samples.map { it[0] }.average().toFloat()
        val avgSat = samples.map { it[1] }.average().toFloat()
        val avgVal = samples.map { it[2] }.average().toFloat()
        val tunedSat = min(0.85f, max(0.38f, avgSat * 1.15f))
        val tunedVal = min(0.92f, max(0.48f, avgVal * 1.05f))
        return Color(AndroidColor.HSVToColor(floatArrayOf(avgHue, tunedSat, tunedVal)))
    }

    private fun shiftHue(color: Color, delta: Float): Color {
        val hsv = FloatArray(3)
        val argb = AndroidColor.argb(
            (color.alpha * 255).toInt(),
            (color.red * 255).toInt(),
            (color.green * 255).toInt(),
            (color.blue * 255).toInt()
        )
        AndroidColor.colorToHSV(argb, hsv)
        hsv[0] = (hsv[0] + delta + 360f) % 360f
        hsv[1] = min(0.8f, max(0.4f, hsv[1]))
        hsv[2] = min(0.85f, max(0.45f, hsv[2]))
        return Color(AndroidColor.HSVToColor(hsv))
    }
}
