package app.glasstavern

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * Секретная тема «Arch Linux» (версия 1.9.0): всё приложение становится логотипом Arch. Терминальный вид (моноширинный шрифт,
 * острые углы, чёрный фон, фирменный синий), все аватарки заменены логотипом, фон — мозаика из логотипов и большой логотип,
 * в заголовках экранов — маленький логотип.
 *
 * Тема открывается во «Встроенных темах»: нужно по три раза подряд нажать на каждую из синих тем ([Themes.BLUE_IDS], логика — [ArchSecret]).
 * Это накладка поверх пользовательских настроек: [Look.arch] включает её, сами настройки не меняются,
 * поэтому выключение (выбор любой другой темы) возвращает прежнее оформление один в один.
 */
const val ARCH_BLUE = 0xFF1793D1L

fun archLook(b: Look): Look = b.copy(
    dark = true, style = "minimal", accent = ARCH_BLUE, accent2 = 0xFF5FB8E8, autoGradient = false,
    bgMode = 1, solidBg = 0xFF0A0A0A, glassAlpha = 0.06f, glassBorder = 0.9f, corner = 2,
    bubbleCorner = 2, bubbleTail = false, bubbleUserAlpha = 0.20f, bubbleBotAlpha = 0.07f,
    fontFamily = 2, avatarShape = 2, bgDim = 0f,
    barCompact = false, barLabels = true, dockAlpha = 0.05f, dockIndicator = 1,
)

const val APP_VERSION = "1.9.0"

/** Логотип Arch Linux (res/drawable-nodpi/arch_logo.png, прозрачный фон). */
@Composable
fun ArchLogo(modifier: Modifier = Modifier, alpha: Float = 1f) {
    Image(painterResource(R.drawable.arch_logo), null, modifier, contentScale = ContentScale.Fit, alpha = alpha)
}

/** Фон темы Arch: чёрный, голубое свечение, мозаика из маленьких логотипов (ряды плывут в разные стороны) и большой логотип по центру. */
@Composable
fun ArchBackdrop(animated: Boolean) {
    val logo: ImageBitmap = ImageBitmap.imageResource(R.drawable.arch_logo)
    val inf = rememberInfiniteTransition(label = "arch")
    val t by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(36000, easing = LinearEasing)), label = "archT")
    val bob by inf.animateFloat(-1f, 1f, infiniteRepeatable(tween(6500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "archBob")
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Color(0xFF0A0A0A))
        val glow = Color(ARCH_BLUE)
        drawRect(Brush.radialGradient(listOf(glow.copy(alpha = 0.24f), Color.Transparent), center = Offset(size.width * 0.5f, size.height * 0.40f), radius = size.width * 1.0f))
        val src = IntSize(logo.width, logo.height)
        // мозаика: чётные ряды едут вправо, нечётные влево; за период сдвиг ровно на шаг, поэтому цикл бесшовный
        val tile = 40.dp.toPx().toInt()
        val step = 96.dp.toPx()
        val shift = if (animated) t * step else 0f
        val cols = (size.width / step).toInt() + 3
        val rows = (size.height / step).toInt() + 3
        for (r in -1 until rows) {
            val dir = if (r % 2 == 0) 1f else -1f
            for (c in -1 until cols) {
                val x = c * step + (if (r % 2 != 0) step / 2f else 0f) + dir * shift
                val y = r * step
                drawImage(logo, IntOffset.Zero, src, IntOffset(x.toInt(), y.toInt()), IntSize(tile, tile), alpha = 0.05f, filterQuality = FilterQuality.Low)
            }
        }
        val big = (size.width * 0.82f).toInt()
        val dy = if (animated) bob * 8.dp.toPx() else 0f
        drawImage(
            logo, IntOffset.Zero, src,
            IntOffset(((size.width - big) / 2f).toInt(), (size.height * 0.40f - big / 2f + dy).toInt()), IntSize(big, big),
            alpha = 0.13f, filterQuality = FilterQuality.Medium,
        )
    }
}
