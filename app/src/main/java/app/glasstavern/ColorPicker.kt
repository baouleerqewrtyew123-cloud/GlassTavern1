package app.glasstavern

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/** Чистая математика цвета (без Android и Compose): HSV ⇄ ARGB и HEX. Проверяется юнит-тестами. Цвета в приложении — Long вида 0xFFRRGGBB. */
object ColorMath {
    fun hex(c: Long): String = "%06X".format(c and 0xFFFFFFL)

    /** «#RGB», «RGB», «RRGGBB», «#RRGGBB» и «AARRGGBB» (альфа отбрасывается: прозрачность в приложении настраивается ползунками). null = не цвет. */
    fun parseHex(s: String): Long? {
        val t = s.trim().removePrefix("#").uppercase()
        val full = when (t.length) {
            3 -> t.map { "$it$it" }.joinToString("")
            6 -> t
            8 -> t.substring(2)
            else -> return null
        }
        if (!full.all { it in '0'..'9' || it in 'A'..'F' }) return null
        return 0xFF000000L or full.toLong(16)
    }

    /** h в градусах (0..360), s и v в 0..1. */
    fun fromHsv(h: Float, s: Float, v: Float): Long {
        val hh = ((h % 360f) + 360f) % 360f
        val ss = s.coerceIn(0f, 1f)
        val vv = v.coerceIn(0f, 1f)
        val c = vv * ss
        val x = c * (1f - abs((hh / 60f) % 2f - 1f))
        val m = vv - c
        val r: Float
        val g: Float
        val b: Float
        when ((hh / 60f).toInt()) {
            0 -> { r = c; g = x; b = 0f }
            1 -> { r = x; g = c; b = 0f }
            2 -> { r = 0f; g = c; b = x }
            3 -> { r = 0f; g = x; b = c }
            4 -> { r = x; g = 0f; b = c }
            else -> { r = c; g = 0f; b = x }
        }
        fun ch(f: Float): Long = ((f + m) * 255f).roundToInt().coerceIn(0, 255).toLong()
        return 0xFF000000L or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }

    /** [h (0..360), s (0..1), v (0..1)] */
    fun toHsv(c: Long): FloatArray {
        val r = ((c shr 16) and 0xFF) / 255f
        val g = ((c shr 8) and 0xFF) / 255f
        val b = (c and 0xFF) / 255f
        val mx = maxOf(r, g, b)
        val mn = minOf(r, g, b)
        val d = mx - mn
        val h = when {
            d == 0f -> 0f
            mx == r -> 60f * (((g - b) / d) % 6f)
            mx == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        return floatArrayOf((h + 360f) % 360f, if (mx == 0f) 0f else d / mx, mx)
    }
}

private val PALETTE: List<Long> = listOf(
    0xFFFF4D4DL, 0xFFFF8A3DL, 0xFFFFC107L, 0xFFFFE94DL, 0xFFB8E636L, 0xFF3DDC84L, 0xFF1DE9B6L, 0xFF22D3EEL,
    0xFF4DA3FFL, 0xFF2E7DFFL, 0xFF5C6BFFL, 0xFF8A5CFFL, 0xFFC15CFFL, 0xFFF04DD8L, 0xFFFF5C9AL, 0xFFFF7A7AL,
    0xFFFFB3B3L, 0xFFFFCFA3L, 0xFFFFE9A3L, 0xFFE6F5A3L, 0xFFA8F0C6L, 0xFFA3F0E6L, 0xFFA3D9FFL, 0xFFB9B9FFL,
    0xFFFFFFFFL, 0xFFD0D3E0L, 0xFF9AA0B5L, 0xFF6B7088L, 0xFF3C3F52L, 0xFF1C1B22L, 0xFF0B0B10L, 0xFF000000L,
)

private val HUES: List<Color> = listOf(
    Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00), Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000),
)

@Composable
private fun Swatch(c: Long, size: Dp, selected: Boolean, onClick: (() -> Unit)? = null) {
    val line = Color.Gray.copy(alpha = if (selected) 1f else 0.5f)
    Box(
        Modifier.size(size).clip(CircleShape).background(Color(c))
            .border(if (selected) 3.dp else 1.dp, line, CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    )
}

/**
 * Выбор цвета для любой настройки: текущий цвет с HEX (нажатие открывает палитру), ряд готовых цветов.
 * Палитра: квадрат насыщенности и яркости, полоса оттенка, HEX, готовые и недавние цвета.
 * Используй вместо ручных рядов кружков и полей HEX: так выбор цвета выглядит одинаково везде.
 */
@Composable
fun ColorChoice(label: String?, current: Long, presets: List<Long>, onPick: (Long) -> Unit) {
    val vm = LocalVM.current
    val tc = textColor(LocalLook.current)
    var open by remember { mutableStateOf(false) }
    if (label != null) Text(label, fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f))
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val shape = RoundedCornerShape(14.dp)
        Row(
            Modifier.clip(shape).background(tc.copy(alpha = 0.06f)).border(1.dp, tc.copy(alpha = 0.16f), shape)
                .clickable { open = true }.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Swatch(current, 28.dp, false)
            Spacer(Modifier.width(8.dp))
            Text("#" + ColorMath.hex(current), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Filled.Colorize, null, Modifier.size(16.dp), tint = LocalContentColor.current.copy(alpha = 0.7f))
        }
        Spacer(Modifier.width(10.dp))
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            presets.forEach { c -> Swatch(c, 34.dp, c == current) { onPick(c) } }
        }
    }
    if (open) ColorPickerDialog(current, { open = false }) { c ->
        vm.pushRecentColor(c)
        onPick(c)
        open = false
    }
}

/** Палитра: квадрат S/V, полоса оттенка, HEX, готовые и недавние цвета. «Было / Стало» показывает результат до применения. */
@Composable
fun ColorPickerDialog(initial: Long, onDismiss: () -> Unit, onApply: (Long) -> Unit) {
    val vm = LocalVM.current
    val start = remember(initial) { ColorMath.toHsv(initial) }
    var h by remember(initial) { mutableFloatStateOf(start[0]) }
    var s by remember(initial) { mutableFloatStateOf(start[1]) }
    var v by remember(initial) { mutableFloatStateOf(start[2]) }
    var hex by remember(initial) { mutableStateOf(ColorMath.hex(initial)) }
    var svBox by remember { mutableStateOf(IntSize.Zero) }
    var hueBox by remember { mutableStateOf(IntSize.Zero) }
    val cur = ColorMath.fromHsv(h, s, v)

    fun setHsv(nh: Float, ns: Float, nv: Float) {
        h = nh; s = ns; v = nv
        hex = ColorMath.hex(ColorMath.fromHsv(nh, ns, nv))
    }
    fun setColor(c: Long) { val a = ColorMath.toHsv(c); setHsv(a[0], a[1], a[2]) }
    fun svAt(o: Offset) {
        if (svBox.width > 0 && svBox.height > 0) setHsv(h, (o.x / svBox.width).coerceIn(0f, 1f), 1f - (o.y / svBox.height).coerceIn(0f, 1f))
    }
    fun hueAt(o: Offset) {
        if (hueBox.width > 0) setHsv((o.x / hueBox.width).coerceIn(0f, 1f) * 359.99f, s, v)
    }
    fun onColor(c: Long): Color = if (Color(c).luminance() > 0.55f) Color.Black else Color.White

    GAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = panelFill(), tonalElevation = 0.dp,
        title = { Text("Выбор цвета") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(14.dp))) {
                    Box(Modifier.weight(1f).fillMaxHeight().background(Color(initial)), contentAlignment = Alignment.Center) {
                        Text("Было", fontSize = 11.sp, color = onColor(initial))
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().background(Color(cur)), contentAlignment = Alignment.Center) {
                        Text("Стало", fontSize = 11.sp, color = onColor(cur))
                    }
                }
                Spacer(Modifier.height(12.dp))

                // квадрат: по горизонтали насыщенность, по вертикали яркость
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1.4f).clip(RoundedCornerShape(16.dp))
                        .onSizeChanged { svBox = it }
                        .drawBehind {
                            drawRect(Brush.horizontalGradient(listOf(Color.White, Color(ColorMath.fromHsv(h, 1f, 1f)))))
                            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                            val p = Offset(s * size.width, (1f - v) * size.height)
                            drawCircle(Color.Black.copy(alpha = 0.35f), 14.dp.toPx(), p)
                            drawCircle(Color(cur), 11.dp.toPx(), p)
                            drawCircle(Color.White, 11.dp.toPx(), p, style = Stroke(2.5.dp.toPx()))
                        }
                        .pointerInput(Unit) { detectTapGestures { o -> svAt(o) } }
                        .pointerInput(Unit) { detectDragGestures(onDragStart = { o -> svAt(o) }, onDrag = { ch, _ -> ch.consume(); svAt(ch.position) }) },
                )
                Spacer(Modifier.height(12.dp))

                // полоса оттенка
                Box(
                    Modifier.fillMaxWidth().height(30.dp).clip(RoundedCornerShape(15.dp))
                        .onSizeChanged { hueBox = it }
                        .drawBehind {
                            drawRect(Brush.horizontalGradient(HUES))
                            val r = 12.dp.toPx()
                            val x = (h / 360f * size.width).coerceIn(r, size.width - r)
                            val p = Offset(x, size.height / 2f)
                            drawCircle(Color.Black.copy(alpha = 0.3f), r + 2.dp.toPx(), p)
                            drawCircle(Color(ColorMath.fromHsv(h, 1f, 1f)), r, p)
                            drawCircle(Color.White, r, p, style = Stroke(2.5.dp.toPx()))
                        }
                        .pointerInput(Unit) { detectTapGestures { o -> hueAt(o) } }
                        .pointerInput(Unit) { detectDragGestures(onDragStart = { o -> hueAt(o) }, onDrag = { ch, _ -> ch.consume(); hueAt(ch.position) }) },
                )

                Field("HEX  (#RRGGBB)", hex, { t ->
                    val f = t.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
                    hex = f
                    if (f.length == 6 || f.length == 3) ColorMath.parseHex(f)?.let { c -> val a = ColorMath.toHsv(c); h = a[0]; s = a[1]; v = a[2] }
                })

                Text("Палитра", fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f), modifier = Modifier.padding(top = 4.dp, bottom = 6.dp))
                PALETTE.chunked(8).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        row.forEach { c -> Swatch(c, 30.dp, c == cur) { setColor(c) } }
                    }
                }
                if (vm.data.recentColors.isNotEmpty()) {
                    Text("Недавние", fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f), modifier = Modifier.padding(top = 8.dp, bottom = 6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        vm.data.recentColors.forEach { c -> Swatch(c, 30.dp, c == cur) { setColor(c) } }
                    }
                }
            }
        },
        confirmButton = { TextButton({ onApply(cur) }) { Text("Применить") } },
        dismissButton = { TextButton(onDismiss) { Text("Отмена") } },
    )
}
