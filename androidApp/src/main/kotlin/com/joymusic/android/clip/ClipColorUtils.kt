package com.joymusic.android.clip

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.scale
import com.materialkolor.quantize.QuantizerCelebi
import kotlin.math.max

enum class ClipBackgroundStyle {
    SOLID,
    GRADIENT,
    BLUR,
}

object ClipColorUtils {
    fun extractSwatchColors(bitmap: Bitmap, maxColors: Int = 6): List<Color> {
        val scaled = if (bitmap.width > 96 || bitmap.height > 96) {
            bitmap.scale(96, 96, false)
        } else {
            bitmap
        }
        val pixels = IntArray(scaled.width * scaled.height)
        scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
        val quantized = QuantizerCelebi.quantize(pixels, 32)
        val hsv = FloatArray(3)
        return quantized.entries
            .sortedByDescending { it.value }
            .map { it.key }
            .filter { argb ->
                AndroidColor.colorToHSV(argb, hsv)
                hsv[1] > 0.15f && hsv[2] > 0.10f
            }
            .distinct()
            .take(maxColors)
            .map { Color(it) }
    }

    fun extractDominantAndAccent(bitmap: Bitmap): Pair<Int, Int> {
        val scaled = if (bitmap.width > 96 || bitmap.height > 96) {
            bitmap.scale(96, 96, false)
        } else {
            bitmap
        }
        val pixels = IntArray(scaled.width * scaled.height)
        scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
        val quantized = QuantizerCelebi.quantize(pixels, 32)
        val hsv = FloatArray(3)

        var darkVibrant: Int? = null
        var darkScore = -1f
        var vibrant: Int? = null
        var vibrantScore = -1f
        var topColor: Int? = null
        var topPop = -1

        for ((argb, pop) in quantized) {
            if (pop > topPop) {
                topPop = pop
                topColor = argb
            }
            AndroidColor.colorToHSV(argb, hsv)
            val sat = hsv[1]
            val valBri = hsv[2]
            if (sat > 0.25f && valBri in 0.12f..0.55f) {
                val score = sat * 2f + (1f - valBri) + (pop.toFloat() / max(1, pixels.size))
                if (score > darkScore) {
                    darkScore = score
                    darkVibrant = argb
                }
            }
            if (sat > 0.35f && valBri > 0.45f) {
                val score = sat * 2f + valBri + (pop.toFloat() / max(1, pixels.size))
                if (score > vibrantScore) {
                    vibrantScore = score
                    vibrant = argb
                }
            }
        }

        val dominant = darkVibrant ?: topColor ?: AndroidColor.rgb(20, 24, 38)
        val accent = vibrant ?: AndroidColor.rgb(255, 120, 80)
        return dominant to accent
    }
}
