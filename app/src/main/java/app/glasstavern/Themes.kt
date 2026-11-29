package app.glasstavern

import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Своя тема оформления: имя и полный [Look] (без привязки к файлам: обои и картинка плашек остаются теми, что сейчас). Живёт в `AppData.userThemes`. */
@Serializable
data class UserTheme(
    val id: String = uid(),
    val name: String = "Моя тема",
    val look: Look = Look(),
)

@Serializable
data class ThemeEntry(val name: String, val look: Look = Look())

/** Файл темы (JSON) для обмена: одна или несколько тем. `format` защищает от случайного импорта чужого JSON. */
@Serializable
data class ThemeFile(
    val format: String = Themes.FORMAT,
    val version: Int = 1,
    val themes: List<ThemeEntry> = emptyList(),
)

/** Встроенная тема: набор значений поверх текущего [Look]. Размер текста, ширина пузырей, язык и прочая «раскладка» не меняются. [blue] — «синяя» (участвует в секрете Arch). */
class BuiltinTheme(val id: String, val name: String, val blue: Boolean = false, val apply: (Look) -> Look)

/**
 * Секрет темы Arch: по три раза подряд нажать на КАЖДУЮ из синих встроенных тем.
 * «Подряд» = три нажатия на одну тему без нажатий на другие и с паузами не дольше [gapMs]. Любое нажатие на другую
 * тему обрывает серию (уже пройденные синие темы остаются). Состояние живёт в памяти процесса. Чистая логика: проверяется юнит-тестами.
 */
class ArchSecret(private val blue: Set<String>, private val gapMs: Long = 2500L) {
    private var streakId = ""
    private var streak = 0
    private var last = 0L
    val done = mutableSetOf<String>()

    /** Нажатие по теме [id] в момент [now] (мс). true = все синие темы пройдены. */
    fun tap(id: String, now: Long): Boolean {
        if (id !in blue) { streakId = ""; streak = 0; return false }
        streak = if (id == streakId && now - last <= gapMs) streak + 1 else 1
        streakId = id
        last = now
        if (streak >= 3) { done += id; streak = 0; streakId = "" }
        return blue.isNotEmpty() && done.containsAll(blue)
    }

    fun reset() { streakId = ""; streak = 0; last = 0L; done.clear() }
}

object Themes {
    const val FORMAT = "glasstavern-theme"
    private const val MAX_IMPORT = 50

    private val pretty = Json(from = json) { prettyPrint = true }

    /** Встроенные темы. Порядок = порядок на экране. Названия — ключи локализации (Strings4). */
    val ALL: List<BuiltinTheme> = listOf(
        BuiltinTheme("min-night", "Минимализм · ночь") {
            it.copy(style = "minimal", dark = true, bgMode = 0, solidBg = 0, glassAlpha = 0.14f, glassBorder = 0.3f, corner = 16,
                bubbleCorner = 16, bubbleUserAlpha = 0.30f, bubbleBotAlpha = 0.12f, animatedBg = false, bgDim = 0f)
        },
        BuiltinTheme("min-day", "Минимализм · день") {
            it.copy(style = "minimal", dark = false, bgMode = 0, solidBg = 0, glassAlpha = 0.14f, glassBorder = 0.3f, corner = 16,
                bubbleCorner = 16, bubbleUserAlpha = 0.28f, bubbleBotAlpha = 0.10f, animatedBg = false, bgDim = 0f)
        },
        BuiltinTheme("amoled", "AMOLED чёрный") {
            it.copy(style = "minimal", dark = true, bgMode = 1, solidBg = 0xFF000000, autoGradient = false, glassAlpha = 0.12f,
                corner = 14, bubbleCorner = 14, bubbleUserAlpha = 0.34f, bubbleBotAlpha = 0.10f)
        },
        BuiltinTheme("glass", "Liquid Glass") {
            it.copy(style = "glass", dark = true, bgMode = 0, solidBg = 0, accent = 0xFF7A8CFF, accent2 = 0xFFD07AFF, glassAlpha = 0.16f, glassBorder = 0.5f, corner = 24,
                bubbleCorner = 22, bubbleUserAlpha = 0.30f, bubbleBotAlpha = 0.14f, animatedBg = true, bgDim = 0.25f)
        },
        BuiltinTheme("glass-light", "Liquid Glass · светлый") {
            it.copy(style = "glass", dark = false, bgMode = 0, solidBg = 0, accent = 0xFF7A8CFF, accent2 = 0xFFD07AFF, glassAlpha = 0.2f, glassBorder = 0.6f, corner = 24,
                bubbleCorner = 22, bubbleUserAlpha = 0.34f, bubbleBotAlpha = 0.18f, animatedBg = true, bgDim = 0.05f)
        },
        // --- синие (три нажатия подряд на каждую открывают секретную тему)
        BuiltinTheme("ocean", "Океан · Liquid Glass", blue = true) {
            it.copy(style = "glass", dark = true, bgMode = 0, solidBg = 0, accent = 0xFF2E7DFF, accent2 = 0xFF22D3EE, autoGradient = false,
                glassAlpha = 0.16f, glassBorder = 0.55f, corner = 24, bubbleCorner = 22, bubbleUserAlpha = 0.32f, bubbleBotAlpha = 0.14f, animatedBg = true, bgDim = 0.25f)
        },
        BuiltinTheme("ice", "Синий лёд · светлый", blue = true) {
            it.copy(style = "glass", dark = false, bgMode = 0, solidBg = 0, accent = 0xFF4DA3FF, accent2 = 0xFF9AD8FF, autoGradient = false,
                glassAlpha = 0.22f, glassBorder = 0.6f, corner = 24, bubbleCorner = 22, bubbleUserAlpha = 0.34f, bubbleBotAlpha = 0.18f, animatedBg = true, bgDim = 0.05f)
        },
        BuiltinTheme("midnight", "Полночь · минимализм", blue = true) {
            it.copy(style = "minimal", dark = true, bgMode = 1, solidBg = 0xFF0A1226, accent = 0xFF3B6CFF, accent2 = 0xFF6C8CFF, autoGradient = false,
                glassAlpha = 0.14f, glassBorder = 0.3f, corner = 16, bubbleCorner = 16, bubbleUserAlpha = 0.32f, bubbleBotAlpha = 0.12f, animatedBg = false, bgDim = 0f)
        },
        BuiltinTheme("deep", "Глубина · Liquid Glass", blue = true) {
            it.copy(style = "glass", dark = true, bgMode = 0, solidBg = 0, accent = 0xFF1E5BFF, accent2 = 0xFF00B4FF, autoGradient = false,
                glassAlpha = 0.20f, glassBorder = 0.6f, corner = 26, bubbleCorner = 24, bubbleUserAlpha = 0.34f, bubbleBotAlpha = 0.16f, animatedBg = true, bgDim = 0.35f)
        },
        // --- остальные
        BuiltinTheme("sunset", "Закат") {
            it.copy(style = "glass", dark = true, bgMode = 0, accent = 0xFFFF6B9A, accent2 = 0xFFFFC857, autoGradient = false,
                glassAlpha = 0.16f, corner = 24, animatedBg = true)
        },
        BuiltinTheme("forest", "Лес") {
            it.copy(style = "minimal", dark = true, bgMode = 0, accent = 0xFF5BE3A0, accent2 = 0xFF3AD1C8, autoGradient = false,
                glassAlpha = 0.14f, animatedBg = false)
        },
        BuiltinTheme("aurora", "Аврора · Liquid Glass") {
            it.copy(style = "glass", dark = true, bgMode = 0, solidBg = 0, accent = 0xFF5BE3A0, accent2 = 0xFF9B7BFF, autoGradient = false,
                glassAlpha = 0.17f, glassBorder = 0.5f, corner = 24, bubbleCorner = 22, bubbleUserAlpha = 0.30f, bubbleBotAlpha = 0.14f, animatedBg = true, bgDim = 0.3f)
        },
        BuiltinTheme("sakura", "Сакура · светлый") {
            it.copy(style = "glass", dark = false, bgMode = 0, solidBg = 0, accent = 0xFFFF7AA8, accent2 = 0xFFFFC2D6, autoGradient = false,
                glassAlpha = 0.22f, glassBorder = 0.6f, corner = 24, bubbleCorner = 22, bubbleUserAlpha = 0.34f, bubbleBotAlpha = 0.18f, animatedBg = true, bgDim = 0.05f)
        },
        BuiltinTheme("graphite", "Графит") {
            it.copy(style = "minimal", dark = true, bgMode = 1, solidBg = 0xFF14161F, accent = 0xFF9AA0B5, accent2 = 0xFFD0D3E0, autoGradient = false,
                glassAlpha = 0.12f, glassBorder = 0.3f, corner = 12, bubbleCorner = 12, bubbleUserAlpha = 0.28f, bubbleBotAlpha = 0.10f, animatedBg = false, bgDim = 0f)
        },
        BuiltinTheme("neon", "Неон · Liquid Glass") {
            it.copy(style = "glass", dark = true, bgMode = 0, solidBg = 0, accent = 0xFFFF2EC4, accent2 = 0xFF22D3EE, autoGradient = false,
                glassAlpha = 0.15f, glassBorder = 0.65f, corner = 22, bubbleCorner = 20, bubbleUserAlpha = 0.34f, bubbleBotAlpha = 0.14f, animatedBg = true, bgDim = 0.4f)
        },
    )

    val BLUE_IDS: Set<String> = ALL.filter { it.blue }.map { it.id }.toSet()

    /** Один общий счётчик секрета на процесс: прогресс не теряется при выходе с экрана. */
    val secret = ArchSecret(BLUE_IDS)

    fun cleanName(n: String, fallback: String = "Моя тема"): String = n.trim().take(40).ifBlank { fallback }

    /**
     * Look без привязки к устройству. [local] = для хранения в приложении (картинки и шрифт остаются ссылками, но сами файлы
     * в тему не входят: обои и картинка плашек всегда те, что выбраны сейчас). Для файла ([local] = false) убирается и шрифт.
     */
    fun portable(l: Look, local: Boolean): Look = l.copy(
        wallpaper = "", sheetBg = "", lang = "auto", arch = false,
        bgMode = if (!local && l.bgMode == 2) 0 else l.bgMode,
        fontFamily = if (!local && l.fontFamily == 3) 0 else l.fontFamily,
        fontId = if (local) l.fontId else "",
    )

    /** Значения из чужого файла приводятся к допустимым диапазонам: кривой JSON не должен ломать экраны. */
    fun sanitize(l: Look): Look {
        fun opaque(c: Long) = 0xFF000000L or (c and 0xFFFFFFL)
        return l.copy(
            accent = opaque(l.accent), accent2 = opaque(l.accent2),
            solidBg = if (l.solidBg == 0L) 0L else opaque(l.solidBg),
            sheetColor = if (l.sheetColor == 0L) 0L else opaque(l.sheetColor),
            glassAlpha = l.glassAlpha.coerceIn(0.02f, 0.6f), glassBorder = l.glassBorder.coerceIn(0f, 1f),
            corner = l.corner.coerceIn(0, 40), bgBlur = l.bgBlur.coerceIn(0, 60), bgDim = l.bgDim.coerceIn(0f, 0.9f),
            fontScale = l.fontScale.coerceIn(0.8f, 1.4f), bubbleUserAlpha = l.bubbleUserAlpha.coerceIn(0.02f, 0.7f),
            bubbleBotAlpha = l.bubbleBotAlpha.coerceIn(0.02f, 0.7f), bubbleCorner = l.bubbleCorner.coerceIn(0, 32),
            msgFont = l.msgFont.coerceIn(12, 24), chatWidth = l.chatWidth.coerceIn(220, 520), gap = l.gap.coerceIn(0, 28),
            avatarSize = l.avatarSize.coerceIn(24, 64), dockScale = l.dockScale.coerceIn(0.8f, 1.3f), dockAlpha = l.dockAlpha.coerceIn(0.02f, 0.6f),
            animSpeed = l.animSpeed.coerceIn(0.5f, 2f), sheetAlpha = l.sheetAlpha.coerceIn(0.3f, 1f), sheetBgDim = l.sheetBgDim.coerceIn(0f, 0.9f),
            bgMode = l.bgMode.coerceIn(0, 1),            // обои из файла не приходят
            fontFamily = l.fontFamily.coerceIn(0, 2), fontId = "",
            avatarShape = l.avatarShape.coerceIn(0, 2), dockPos = l.dockPos.coerceIn(0, 1), dockIndicator = l.dockIndicator.coerceIn(0, 1),
            emotionMode = l.emotionMode.coerceIn(0, 1),
            scrollBarWidth = l.scrollBarWidth.coerceIn(2, 10), scrollBarAlpha = l.scrollBarAlpha.coerceIn(0.1f, 1f),
            scrollBarColor = if (l.scrollBarColor == 0L) 0L else opaque(l.scrollBarColor),
            style = if (l.style == "glass") "glass" else "minimal",
            wallpaper = "", sheetBg = "", lang = "auto", arch = false,
        )
    }

    /** Тема поверх текущих настроек: язык, тема Arch и свои картинки (обои, плашки) не трогаются; шрифт, которого нет на устройстве, не применяется. */
    fun merge(cur: Look, t: Look, hasFont: (String) -> Boolean = { true }): Look {
        val fontMissing = t.fontFamily == 3 && !hasFont(t.fontId)
        return t.copy(
            lang = cur.lang, arch = false, wallpaper = cur.wallpaper, sheetBg = cur.sheetBg,
            bgMode = if (t.bgMode == 2 && cur.wallpaper.isBlank()) 0 else t.bgMode,
            fontFamily = if (fontMissing) cur.fontFamily else t.fontFamily,
            fontId = if (fontMissing) cur.fontId else t.fontId,
        )
    }

    fun exportJson(entries: List<Pair<String, Look>>): String =
        pretty.encodeToString(ThemeFile(themes = entries.map { (n, l) -> ThemeEntry(cleanName(n), portable(l, local = false)) }))

    /** Темы из файла или null, если это не файл тем GlassTavern. */
    fun parse(text: String): List<UserTheme>? = runCatching {
        val f = json.decodeFromString<ThemeFile>(text)
        if (f.format != FORMAT) null
        else f.themes.take(MAX_IMPORT).map { UserTheme(name = cleanName(it.name), look = sanitize(it.look)) }.takeIf { it.isNotEmpty() }
    }.getOrNull()
}

// ====================================================================== экран «Темы»

private fun tick(view: android.view.View, strong: Boolean) {
    runCatching { view.performHapticFeedback(if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK) }
}

/** Миниатюра темы: фон с пятнами цвета, два пузыря, док. Рисуется по [Look] темы, а не по текущему оформлению. */
@Composable
private fun ThemePreview(look: Look, modifier: Modifier) {
    val a1 = Color(look.accent)
    val a2 = Color(look.accent2)
    val glassy = !look.minimal()
    val ink = if (look.dark) Color.White else Color.Black
    val bg = look.baseBg()
    Canvas(modifier) {
        drawRect(bg)
        if (look.bgMode != 1) {
            val s = if (look.minimal()) (if (look.dark) 0.32f else 0.26f) else (if (look.dark) 0.85f else 0.6f)
            val r = size.width * 0.75f
            val c1 = Offset(size.width * 0.22f, size.height * 0.28f)
            val c2 = Offset(size.width * 0.82f, size.height * 0.78f)
            drawCircle(Brush.radialGradient(listOf(a1.copy(alpha = s), Color.Transparent), center = c1, radius = r), radius = r, center = c1)
            drawCircle(Brush.radialGradient(listOf(a2.copy(alpha = s), Color.Transparent), center = c2, radius = r), radius = r, center = c2)
        }
        val cr = CornerRadius(minOf(look.bubbleCorner.toFloat(), 18f).dp.toPx() * 0.7f)
        val bw = size.width * 0.56f
        val bh = size.height * 0.24f
        // сообщение персонажа
        drawRoundRect(ink.copy(alpha = if (glassy) 0.18f else 0.10f), Offset(size.width * 0.08f, size.height * 0.13f), Size(bw, bh), cr)
        if (glassy) drawRoundRect(ink.copy(alpha = 0.32f), Offset(size.width * 0.08f, size.height * 0.13f), Size(bw, bh), cr, style = Stroke(1.dp.toPx()))
        // моё сообщение в цвете акцента
        drawRoundRect(a1.copy(alpha = 0.78f), Offset(size.width * 0.92f - bw * 0.8f, size.height * 0.45f), Size(bw * 0.8f, bh), cr)
        // док и индикатор
        val dw = size.width * 0.62f
        val dh = size.height * 0.15f
        val dx = (size.width - dw) / 2f
        val dy = size.height * 0.80f
        drawRoundRect(ink.copy(alpha = if (glassy) 0.16f else 0.10f), Offset(dx, dy), Size(dw, dh), CornerRadius(dh / 2f))
        drawRoundRect(a2.copy(alpha = 0.9f), Offset(dx + dw * 0.08f, dy + dh * 0.2f), Size(dw * 0.2f, dh * 0.6f), CornerRadius(dh * 0.3f))
    }
}

@Composable
private fun ThemeCard(name: String, look: Look, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cur = LocalLook.current
    val tc = textColor(cur)
    val shape = RoundedCornerShape(18.dp)
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.96f else 1f, spring(Spring.DampingRatioMediumBouncy, 500f), label = "themeCard")
    val ring by animateColorAsState(if (selected) Color(cur.accent) else tc.copy(alpha = 0.14f), tween(220), label = "themeRing")
    Column(
        modifier.graphicsLayer { scaleX = sc; scaleY = sc }.clip(shape).border(if (selected) 2.dp else 1.dp, ring, shape)
            .background(tc.copy(alpha = 0.04f)).clickable(interactionSource = src, indication = null, onClick = onClick),
    ) {
        Box {
            ThemePreview(look, Modifier.fillMaxWidth().height(92.dp))
            if (selected) Icon(Icons.Filled.CheckCircle, null, Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp), tint = Color.White)
        }
        Text(name, Modifier.padding(horizontal = 10.dp, vertical = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** Карточка секретной темы: логотип Arch на тёмном фоне, моноширинный шрифт. */
@Composable
private fun ArchCard(selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    val ring by animateColorAsState(if (selected) Color(ARCH_BLUE) else Color(ARCH_BLUE).copy(alpha = 0.45f), tween(220), label = "archRing")
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Color(0xFF0A0A0A)).border(if (selected) 2.dp else 1.dp, ring, shape)
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArchLogo(Modifier.size(52.dp))
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text("Arch Linux", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color(ARCH_BLUE))
            Text("I use Arch, btw.", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
        }
        if (selected) Icon(Icons.Filled.CheckCircle, null, tint = Color(ARCH_BLUE))
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onOk: (String) -> Unit, onDismiss: () -> Unit) {
    var t by remember { mutableStateOf(initial) }
    GAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = panelFill(), tonalElevation = 0.dp,
        title = { Text(title) },
        text = { Field("Название темы", t, { t = it.take(40) }) },
        confirmButton = { TextButton({ onOk(t) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onDismiss) { Text("Отмена") } },
    )
}

/** Встроенные и свои темы. Секрет: по три раза подряд нажать на каждую синюю тему — в списке появится тема Arch Linux. */
@Composable
fun ThemesScreen(onBack: () -> Unit) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    val view = LocalView.current
    val d = vm.data
    val l = d.look
    var saveDialog by remember { mutableStateOf(false) }
    var renameId by remember { mutableStateOf<String?>(null) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var exportIds by remember { mutableStateOf<List<String>?>(null) }
    val export = rememberExporter("glasstavern-themes.json") { vm.exportThemes(exportIds) }
    val exportG = rememberVaultGate(export)
    val import = rememberPicker("*/*") { b ->
        val n = vm.importThemes(String(b, Charsets.UTF_8))
        Toast.makeText(ctx, tr(if (n > 0) "Тем импортировано: $n" else "Не удалось прочитать файл темы"), Toast.LENGTH_SHORT).show()
    }
    val importG = rememberVaultGate(import)

    fun tapBuiltin(t: BuiltinTheme) {
        vm.applyTheme(t)
        if (d.archUnlocked) return
        val before = Themes.secret.done.size
        val found = Themes.secret.tap(t.id, System.currentTimeMillis())
        if (found) {
            Themes.secret.reset()
            vm.unlockArch()
            tick(view, true)
            Toast.makeText(ctx, tr("Найдена секретная тема!"), Toast.LENGTH_LONG).show()
        } else if (Themes.secret.done.size > before) tick(view, false)
    }

    Page("Темы", onBack) {
        SectionTitle("ВСТРОЕННЫЕ ТЕМЫ")
        Themes.ALL.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { t ->
                    val pv = remember(t.id) { t.apply(Look()) }
                    ThemeCard(t.name, pv, t.apply(l) == l, Modifier.weight(1f)) { tapBuiltin(t) }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Text("Тема меняет цвета, фон, стекло, скругления и пузыри. Размер текста, ширина пузырей, язык, обои и картинка плашек остаются как есть.", fontSize = 11.sp,
            modifier = Modifier.padding(top = 4.dp), color = LocalContentColor.current.copy(alpha = 0.55f))

        AnimatedVisibility(d.archUnlocked, enter = fadeIn(tween(700)) + expandVertically(spring(Spring.DampingRatioMediumBouncy, 300f)) + scaleIn(tween(500), initialScale = 0.85f)) {
            Column {
                SectionTitle("СЕКРЕТНАЯ ТЕМА")
                ArchCard(l.arch) { vm.setArch(!l.arch) }
                Text("Всё становится логотипом Arch: аватарки, фон, заголовки. Любая другая тема выключает её.", fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp), color = LocalContentColor.current.copy(alpha = 0.55f))
            }
        }

        SectionTitle("МОИ ТЕМЫ")
        GButton("Сохранить текущий вид как тему", { saveDialog = true }, Modifier.fillMaxWidth(), primary = true, icon = Icons.Filled.Add)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GButton("Импорт темы", importG, Modifier.weight(1f), icon = Icons.Filled.Download)
            GButton("Экспорт текущей", { exportIds = null; exportG() }, Modifier.weight(1f), icon = Icons.Filled.Share)
        }
        if (d.userThemes.isEmpty()) {
            Text("Своих тем пока нет. Настрой внешний вид и сохрани его: тема останется в приложении и попадёт в бэкап. Файл темы (JSON) можно отправить другу и импортировать.", fontSize = 12.sp,
                modifier = Modifier.padding(top = 10.dp), color = LocalContentColor.current.copy(alpha = 0.6f))
        } else {
            d.userThemes.forEach { u ->
                val merged = Themes.merge(l, u.look) { Fonts.exists(it) }
                Glass(Modifier.fillMaxWidth().padding(top = 8.dp), onClick = { vm.applyUserTheme(u.id) }) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ThemePreview(u.look, Modifier.size(width = 72.dp, height = 52.dp).clip(RoundedCornerShape(10.dp)))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(raw(u.name), fontWeight = FontWeight.SemiBold, maxLines = 1)
                            if (merged == l) Text("Применена", fontSize = 11.sp, color = Color(l.accent))
                        }
                        IconBtn(Icons.Filled.Edit, { renameId = u.id }, size = 36.dp)
                        IconBtn(Icons.Filled.Share, { exportIds = listOf(u.id); exportG() }, size = 36.dp)
                        IconBtn(Icons.Filled.Delete, { deleteId = u.id }, size = 36.dp)
                    }
                }
            }
            GButton("Экспорт всех моих тем", { exportIds = d.userThemes.map { it.id }; exportG() }, Modifier.fillMaxWidth().padding(top = 10.dp), icon = Icons.Filled.Share)
        }
        Text("В файл темы входят цвета, фон, стекло, скругления, пузыри и док. Обои, картинка плашек и свои шрифты не входят.", fontSize = 11.sp,
            modifier = Modifier.padding(top = 8.dp), color = LocalContentColor.current.copy(alpha = 0.55f))
    }

    if (saveDialog) NameDialog("Сохранить тему", tr("Моя тема") + " " + (d.userThemes.size + 1), { n -> vm.saveCurrentTheme(n); saveDialog = false }, { saveDialog = false })
    renameId?.let { id ->
        val u = d.userThemes.firstOrNull { it.id == id }
        if (u == null) renameId = null
        else NameDialog("Переименовать тему", u.name, { n -> vm.renameTheme(id, n); renameId = null }, { renameId = null })
    }
    deleteId?.let { id ->
        ConfirmDialog("Удалить тему?", "Сам внешний вид не изменится, пропадёт только сохранённая тема.", { vm.deleteTheme(id); deleteId = null }, { deleteId = null })
    }
}
