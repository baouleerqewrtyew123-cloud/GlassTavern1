package app.glasstavern

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Авто-градиент: два акцентных цвета из аватарки (без внешних библиотек). */
object Palette {
    private val cache = HashMap<String, Pair<Color, Color>?>()
    fun has(key: String) = cache.containsKey(key)
    fun cached(key: String): Pair<Color, Color>? = cache[key]

    fun extract(src: Bitmap, key: String): Pair<Color, Color>? = vivid(src).also { cache[key] = it }

    /**
     * Два акцентных цвета картинки без кеширования (для кроппера аватарки: пересчитывается при каждом сдвиге рамки).
     * Если картинка серая (цветных пикселей нет), берётся её средний тон: пара из светлого и тёмного оттенка.
     */
    fun colors(src: Bitmap): Pair<Color, Color>? = vivid(src) ?: tone(src)

    private fun tone(src: Bitmap): Pair<Color, Color>? {
        val bmp = Bitmap.createScaledBitmap(src, 16, 16, true)
        var r = 0L; var g = 0L; var b = 0L
        for (y in 0 until 16) for (x in 0 until 16) {
            val p = bmp.getPixel(x, y)
            r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
        }
        val n = 256f
        val avg = Color(r / n / 255f, g / n / 255f, b / n / 255f)
        return androidx.compose.ui.graphics.lerp(avg, Color.White, 0.25f) to androidx.compose.ui.graphics.lerp(avg, Color.Black, 0.35f)
    }

    private fun vivid(src: Bitmap): Pair<Color, Color>? {
        val bmp = Bitmap.createScaledBitmap(src, 40, 40, true)
        val w = DoubleArray(12); val ss = DoubleArray(12); val vv = DoubleArray(12); val cnt = IntArray(12)
        val hsv = FloatArray(3)
        for (y in 0 until 40) for (x in 0 until 40) {
            android.graphics.Color.colorToHSV(bmp.getPixel(x, y), hsv)
            val s = hsv[1]; val v = hsv[2]
            if (v < 0.18f || s < 0.15f) continue
            val bin = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
            w[bin] += (s * v).toDouble(); ss[bin] += s.toDouble(); vv[bin] += v.toDouble(); cnt[bin]++
        }
        val order = (0 until 12).sortedByDescending { w[it] }
        val b1 = order[0]
        if (w[b1] <= 0.0) return null
        fun col(bin: Int): Color {
            val s = (ss[bin] / cnt[bin]).toFloat().coerceIn(0.45f, 0.85f)
            val v = (vv[bin] / cnt[bin]).toFloat().coerceIn(0.78f, 1f)
            return Color.hsv(bin * 30f + 15f, s, v)
        }
        fun dist(a: Int, b: Int): Int { val d = Math.abs(a - b); return minOf(d, 12 - d) }
        val b2 = order.drop(1).firstOrNull { w[it] > w[b1] * 0.25 && dist(it, b1) >= 2 }
        val c1 = col(b1)
        val c2 = if (b2 != null) col(b2) else Color.hsv(((b1 * 30f + 15f) + 40f) % 360f, 0.6f, 1f)
        return c1 to c2
    }
}

@Composable
fun rememberAutoColors(file: String): Pair<Color, Color>? {
    if (file.isBlank()) return null
    val img = rememberImg(file, 96)
    var res by remember(file) { mutableStateOf(Palette.cached(file)) }
    LaunchedEffect(img, file) {
        if (img != null && !Palette.has(file)) {
            res = withContext(Dispatchers.Default) { Palette.extract(img.asAndroidBitmap(), file) }
        }
    }
    return res
}
