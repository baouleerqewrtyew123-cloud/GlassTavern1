package app.glasstavern

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Геометрия кадрирования (без Android): проверяется юнит-тестами. Система: рамка — квадрат [s] px по центру области, картинка смещена на (ox, oy) от центра. */
object CropMath {
    const val MAX_ZOOM = 8f

    /** Масштаб, при котором картинка ровно закрывает рамку (режим «cover»). */
    fun base(bw: Int, bh: Int, s: Float): Float = maxOf(s / bw, s / bh)

    /** Зум и сдвиг, ограниченные так, чтобы картинка всегда закрывала рамку целиком. Возвращает [зум, ox, oy]. */
    fun clamp(bw: Int, bh: Int, s: Float, z: Float, ox: Float, oy: Float): FloatArray {
        val zz = z.coerceIn(1f, MAX_ZOOM)
        val sc = base(bw, bh, s) * zz
        val mx = maxOf(0f, (bw * sc - s) / 2f)
        val my = maxOf(0f, (bh * sc - s) / 2f)
        return floatArrayOf(zz, ox.coerceIn(-mx, mx), oy.coerceIn(-my, my))
    }

    /** Квадрат кадра в координатах исходной картинки: [left, top, size]. */
    fun source(bw: Int, bh: Int, s: Float, z: Float, ox: Float, oy: Float): FloatArray {
        val sc = base(bw, bh, s) * z
        return floatArrayOf(bw / 2f + (-s / 2f - ox) / sc, bh / 2f + (-s / 2f - oy) / sc, s / sc)
    }

    /** Новый сдвиг при смене зума z0 → z1 так, чтобы точка (px, py) (относительно центра области) осталась под пальцем. Возвращает [ox, oy]. */
    fun zoomAround(z0: Float, z1: Float, ox: Float, oy: Float, px: Float, py: Float): FloatArray {
        val k = z1 / z0
        return floatArrayOf(px - (px - ox) * k, py - (py - oy) * k)
    }
}

private fun decodeForCrop(bytes: ByteArray): Bitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
    if (o.outWidth <= 0 || o.outHeight <= 0) return null
    var s = 1
    while (o.outWidth / (s * 2) >= 1600 || o.outHeight / (s * 2) >= 1600) s *= 2
    var b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
    val big = maxOf(b.width, b.height)
    if (big > 2200) {
        val k = 2200f / big
        b = Bitmap.createScaledBitmap(b, (b.width * k).roundToInt().coerceAtLeast(1), (b.height * k).roundToInt().coerceAtLeast(1), true)
    }
    // ориентация из EXIF (фото с камеры часто «лежат» набок)
    val orient = runCatching {
        android.media.ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)
    }.getOrDefault(1)
    val m = Matrix()
    when (orient) {
        2 -> m.setScale(-1f, 1f)
        3 -> m.setRotate(180f)
        4 -> m.setScale(1f, -1f)
        5 -> { m.setRotate(90f); m.postScale(-1f, 1f) }
        6 -> m.setRotate(90f)
        7 -> { m.setRotate(-90f); m.postScale(-1f, 1f) }
        8 -> m.setRotate(270f)
        else -> return b
    }
    return runCatching { Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true) }.getOrDefault(b)
}

private fun rotated(b: Bitmap, deg: Float): Bitmap {
    val m = Matrix().apply { setRotate(deg) }
    return runCatching { Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true) }.getOrDefault(b)
}

/** Вырезает квадрат [r] = [left, top, size] из [b] и масштабирует до [out]×[out]. */
private fun renderCrop(b: Bitmap, r: FloatArray, out: Int): ByteArray {
    val res = Bitmap.createBitmap(out, out, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(res)
    val p = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
    val l = r[0].roundToInt().coerceIn(0, b.width - 1)
    val t = r[1].roundToInt().coerceIn(0, b.height - 1)
    val rr = (r[0] + r[2]).roundToInt().coerceIn(l + 1, b.width)
    val bb = (r[1] + r[2]).roundToInt().coerceIn(t + 1, b.height)
    c.drawBitmap(b, android.graphics.Rect(l, t, rr, bb), android.graphics.Rect(0, 0, out, out), p)
    val bos = ByteArrayOutputStream()
    res.compress(Bitmap.CompressFormat.PNG, 100, bos)
    return bos.toByteArray()
}

/** Контур окна обрезки по форме аватарки: 0 круг, 1 скруглённый, 2 квадрат (как в Glass.kt: avatarShape). */
private fun cropPath(rect: Rect, mask: Int): Path = Path().apply {
    when (mask) {
        0 -> addOval(rect)
        1 -> addRoundRect(RoundRect(rect, CornerRadius(rect.width * 0.28f)))
        else -> addRoundRect(RoundRect(rect, CornerRadius(rect.width * 0.05f)))
    }
}

/**
 * Выбор фото и встроенная обрезка: возвращает функцию «открыть выбор». После выбора появляется [AvatarCropper],
 * готовый квадрат (PNG 512×512) приходит в [onCropped]. Используй для аватарок персонажей, персон и т. п.
 */
@Composable
fun rememberAvatarPicker(onCropped: (ByteArray) -> Unit): () -> Unit {
    var raw by remember { mutableStateOf<ByteArray?>(null) }
    val cb = rememberUpdatedState(onCropped)
    val pick = rememberPicker("image/*") { b -> raw = b }
    raw?.let { bytes ->
        AvatarCropper(bytes, onCancel = { raw = null }, onDone = { out -> raw = null; cb.value(out) })
    }
    return pick
}

/**
 * Обрезка аватарки. Двигай одним пальцем, масштабируй щипком, двойное касание — приближение. Вокруг рамки — сетка третей,
 * угловые скобки и пульсирующая подсветка. Главное: фон экрана плавно перекрашивается в цвета той части фото,
 * что сейчас в рамке (те же цвета потом использует авто-градиент чата). Форму рамки можно переключать (на результат не влияет:
 * сохраняется квадрат, форму задают настройки «Аватарки»).
 */
@Composable
fun AvatarCropper(bytes: ByteArray, onCancel: () -> Unit, onDone: (ByteArray) -> Unit) {
    val look = LocalLook.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bmp by remember(bytes) { mutableStateOf<Bitmap?>(null) }
    var z by remember { mutableFloatStateOf(1f) }
    var ox by remember { mutableFloatStateOf(0f) }
    var oy by remember { mutableFloatStateOf(0f) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var mask by remember { mutableIntStateOf(look.avatarShape.coerceIn(0, 2)) }
    var touching by remember { mutableStateOf(false) }
    var tone by remember { mutableStateOf<Pair<Color, Color>?>(null) }
    var busy by remember { mutableStateOf(false) }
    val intro = remember { Animatable(0f) }
    val finish = remember { Animatable(0f) }

    fun cropS(): Float = minOf(area.width, area.height) * 0.86f

    /** Применить зум и сдвиг с ограничением по границам картинки. */
    fun place(nz: Float, nx: Float, ny: Float) {
        val b = bmp ?: return
        val s = cropS()
        if (s <= 0f) return
        val r = CropMath.clamp(b.width, b.height, s, nz, nx, ny)
        z = r[0]; ox = r[1]; oy = r[2]
    }

    LaunchedEffect(bytes) {
        val r = withContext(Dispatchers.Default) { runCatching { decodeForCrop(bytes) }.getOrNull() }
        if (r == null) {
            Toast.makeText(ctx, tr("Не удалось открыть картинку"), Toast.LENGTH_SHORT).show()
            onCancel()
        } else bmp = r
    }
    LaunchedEffect(Unit) { intro.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
    LaunchedEffect(area, bmp) { place(z, ox, oy) }
    // сетка показывается, пока кадр двигают, и гаснет через полсекунды после остановки
    LaunchedEffect(z, ox, oy) { touching = true; delay(550); touching = false }
    // цвета фона: пересчитываются с задержкой, пока кадр двигают, рука не «тормозит»
    LaunchedEffect(bmp, z, ox, oy, area) {
        val b = bmp ?: return@LaunchedEffect
        val s = cropS()
        if (s <= 0f) return@LaunchedEffect
        delay(110)
        val r = CropMath.source(b.width, b.height, s, z, ox, oy)
        val c = withContext(Dispatchers.Default) {
            val l = r[0].roundToInt().coerceIn(0, b.width - 1)
            val t = r[1].roundToInt().coerceIn(0, b.height - 1)
            val w = r[2].roundToInt().coerceIn(1, b.width - l)
            val h = r[2].roundToInt().coerceIn(1, b.height - t)
            runCatching { Palette.colors(Bitmap.createBitmap(b, l, t, w, h)) }.getOrNull()
        }
        if (c != null) tone = c
    }

    val c1 by animateColorAsState(tone?.first ?: Color(look.accent), tween(650), label = "cropC1")
    val c2 by animateColorAsState(tone?.second ?: Color(look.accent2), tween(650), label = "cropC2")
    val inf = rememberInfiniteTransition(label = "cropInf")
    val drift by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(18000, easing = LinearEasing)), label = "cropDrift")
    val pulse by inf.animateFloat(0.65f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "cropPulse")
    val gridA by animateFloatAsState(if (touching) 0.6f else 0.14f, tween(240), label = "cropGrid")
    val img = remember(bmp) { bmp?.asImageBitmap() }
    val dark = look.copy(dark = true)

    Dialog(onDismissRequest = { if (!busy) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        CompositionLocalProvider(LocalLook provides dark, LocalContentColor provides Color.White) {
            Box(Modifier.fillMaxSize().background(Color(0xFF07070B))) {
                // живой фон: два пятна в цветах кадра медленно плывут
                Canvas(Modifier.fillMaxSize()) {
                    val a = drift * 2f * PI.toFloat()
                    val w = size.width
                    val h = size.height
                    fun blob(c: Color, x: Float, y: Float, r: Float) {
                        val o = Offset(x, y)
                        drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.62f), Color.Transparent), center = o, radius = r), radius = r, center = o)
                    }
                    blob(c1, w * (0.25f + 0.22f * cos(a)), h * (0.22f + 0.12f * sin(a)), w * 1.1f)
                    blob(c2, w * (0.78f + 0.18f * sin(a)), h * (0.70f + 0.14f * cos(a)), w * 1.15f)
                    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Transparent, Color.Black.copy(alpha = 0.45f))))
                }
                Column(
                    Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)
                        .graphicsLayer {
                            alpha = intro.value
                            val k = 0.94f + 0.06f * intro.value
                            scaleX = k; scaleY = k
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Обрезка аватарки", fontWeight = FontWeight.SemiBold, fontSize = 20.sp, color = Color.White)
                    Text("Двигай и масштабируй щипком. Фон подстраивается под цвета кадра.", fontSize = 12.sp, color = Color.White.copy(alpha = 0.65f), modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.height(8.dp))

                    Box(
                        Modifier.weight(1f).fillMaxWidth().onSizeChanged { area = it }
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = { o ->
                                    val b = bmp
                                    if (b != null && !busy) {
                                        val z0 = z
                                        val z1 = if (z0 > 1.5f) 1f else 2.5f
                                        val x0 = ox
                                        val y0 = oy
                                        val t = CropMath.zoomAround(z0, z1, x0, y0, o.x - area.width / 2f, o.y - area.height / 2f)
                                        scope.launch {
                                            animate(0f, 1f, animationSpec = tween(300, easing = FastOutSlowInEasing)) { f, _ ->
                                                place(z0 + (z1 - z0) * f, x0 + (t[0] - x0) * f, y0 + (t[1] - y0) * f)
                                            }
                                        }
                                    }
                                })
                            }
                            .pointerInput(Unit) {
                                detectTransformGestures { centroid, pan, zoom, _ ->
                                    val b = bmp
                                    if (b != null && !busy) {
                                        val nz = (z * zoom).coerceIn(1f, CropMath.MAX_ZOOM)
                                        val px = centroid.x - area.width / 2f
                                        val py = centroid.y - area.height / 2f
                                        val t = CropMath.zoomAround(z, nz, ox, oy, px, py)
                                        place(nz, t[0] + pan.x, t[1] + pan.y)
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (img == null) CircularProgressIndicator(color = c1)
                        Canvas(Modifier.fillMaxSize()) {
                            val b = bmp ?: return@Canvas
                            val im = img ?: return@Canvas
                            val s = cropS()
                            if (s <= 0f) return@Canvas
                            val pop = 1f - 0.05f * sin(PI.toFloat() * finish.value)
                            val sc = CropMath.base(b.width, b.height, s) * z
                            val dw = b.width * sc
                            val dh = b.height * sc
                            val cx = size.width / 2f + ox
                            val cy = size.height / 2f + oy
                            drawImage(
                                im, IntOffset.Zero, IntSize(b.width, b.height),
                                IntOffset((cx - dw / 2f).roundToInt(), (cy - dh / 2f).roundToInt()), IntSize(dw.roundToInt(), dh.roundToInt()),
                                filterQuality = FilterQuality.Medium,
                            )
                            val half = s * pop / 2f
                            val rect = Rect(size.width / 2f - half, size.height / 2f - half, size.width / 2f + half, size.height / 2f + half)
                            val hole = cropPath(rect, mask)
                            // затемнение вокруг рамки (чётно-нечётная заливка вырезает окно)
                            val dim = Path().apply {
                                fillType = PathFillType.EvenOdd
                                addRect(Rect(0f, 0f, size.width, size.height))
                                addPath(hole)
                            }
                            drawPath(dim, Color.Black.copy(alpha = 0.64f))
                            // сетка третей внутри окна
                            clipPath(hole) {
                                for (i in 1..2) {
                                    val gx = rect.left + rect.width * i / 3f
                                    val gy = rect.top + rect.height * i / 3f
                                    drawLine(Color.White.copy(alpha = gridA), Offset(gx, rect.top), Offset(gx, rect.bottom), 1.dp.toPx())
                                    drawLine(Color.White.copy(alpha = gridA), Offset(rect.left, gy), Offset(rect.right, gy), 1.dp.toPx())
                                }
                            }
                            // подсветка контура в цвет кадра
                            drawPath(hole, c1.copy(alpha = 0.28f * pulse + 0.5f * finish.value), style = Stroke(7.dp.toPx()))
                            drawPath(hole, Color.White.copy(alpha = 0.9f), style = Stroke(1.5.dp.toPx()))
                            // угловые скобки выезжают к рамке при открытии
                            val out = (1f - intro.value) * 36.dp.toPx()
                            val len = 20.dp.toPx()
                            val bw = 3.dp.toPx()
                            val br = Color.White.copy(alpha = intro.value)
                            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                                val px = x + dx * (4.dp.toPx() + out)
                                val py = y + dy * (4.dp.toPx() + out)
                                drawLine(br, Offset(px, py), Offset(px - dx * len, py), bw)
                                drawLine(br, Offset(px, py), Offset(px, py - dy * len), bw)
                            }
                            corner(rect.left, rect.top, -1f, -1f)
                            corner(rect.right, rect.top, 1f, -1f)
                            corner(rect.left, rect.bottom, -1f, 1f)
                            corner(rect.right, rect.bottom, 1f, 1f)
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Масштаб", fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
                        Slider(
                            value = z, onValueChange = { nz ->
                                val t = CropMath.zoomAround(z, nz, ox, oy, 0f, 0f)
                                place(nz, t[0], t[1])
                            },
                            valueRange = 1f..CropMath.MAX_ZOOM, enabled = !busy && bmp != null,
                            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                            colors = SliderDefaults.colors(thumbColor = c1, activeTrackColor = c1, inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
                        )
                        IconBtn(Icons.Filled.RotateRight, {
                            val b = bmp
                            if (b != null && !busy) { bmp = rotated(b, 90f); z = 1f; ox = 0f; oy = 0f }
                        }, tint = Color.White)
                        IconBtn(Icons.Filled.Refresh, { if (!busy) { z = 1f; ox = 0f; oy = 0f } }, tint = Color.White)
                    }
                    ChipRow {
                        listOf("Круг", "Скруглённый", "Квадрат").forEachIndexed { i, n -> Chip(n, mask == i) { mask = i } }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val shape = RoundedCornerShape(18.dp)
                        Box(
                            Modifier.weight(1f).clip(shape).background(Color.White.copy(alpha = 0.12f))
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (!busy) onCancel() }
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text("Отмена", color = Color.White, fontWeight = FontWeight.Medium) }
                        Box(
                            Modifier.weight(1f).clip(shape).background(Brush.horizontalGradient(listOf(c1, c2)))
                                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                    val b = bmp
                                    if (b != null && !busy && cropS() > 0f) {
                                        busy = true
                                        scope.launch {
                                            finish.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
                                            val r = CropMath.source(b.width, b.height, cropS(), z, ox, oy)
                                            val out = withContext(Dispatchers.Default) { renderCrop(b, r, 512) }
                                            onDone(out)
                                        }
                                    }
                                }
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(if (busy) "Готовим…" else "Готово", color = Color.White, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}
