package app.glasstavern

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ACCENTS = listOf(
    0xFF7A8CFFL, 0xFFD07AFFL, 0xFFFF6B9AL, 0xFFFF8A5BL, 0xFFFFC857L,
    0xFF5BE3A0L, 0xFF3AD1C8L, 0xFF4DA3FFL, 0xFFFFFFFFL, 0xFF9AA0B5L,
)

private val PANEL_COLORS = listOf(
    0xFF1C1B22L, 0xFF000000L, 0xFF14161FL, 0xFF1A1020L, 0xFF0F1A17L, 0xFF1B2A4AL, 0xFF3A1D2EL, 0xFFF3F4F8L, 0xFFFFFFFFL, 0xFFFFF4E8L,
)

private val SOLIDS = listOf(0xFF000000L, 0xFF0B0B10L, 0xFF14161F, 0xFF1C1B22L, 0xFF0F1A17L, 0xFF1A1020L, 0xFFF3F4F8L, 0xFFFFFFFFL, 0xFFFFF4E8L)

@Composable
private fun Choice(options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    ChipRow { options.forEachIndexed { i, s -> Chip(s, i == selected) { onPick(i) } } }
}

@Composable
private fun LivePreview() {
    val look = LocalLook.current
    Box(Modifier.fillMaxWidth().height(170.dp).padding(vertical = 6.dp).clip(RoundedCornerShape(20.dp))) {
        Backdrop(look)
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val r = look.bubbleCorner.dp
            val tail = if (look.bubbleTail) 4.dp else r
            Row(verticalAlignment = Alignment.Bottom) {
                if (look.showAvatars) { Avatar("A", "", (look.avatarSize).dp); Spacer(Modifier.width(8.dp)) }
                Glass(alpha = look.bubbleBotAlpha, shape = RoundedCornerShape(r, r, r, tail)) {
                    Text("Привет! Так выглядят сообщения.", Modifier.padding(12.dp, 8.dp), fontSize = look.msgFont.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Glass(alpha = look.bubbleUserAlpha, tint = Color(look.accent), shape = RoundedCornerShape(r, r, tail, r)) {
                    Text("А так мои.", Modifier.padding(12.dp, 8.dp), fontSize = look.msgFont.sp)
                }
            }
        }
    }
}

/** Как будет выглядеть плашка меню/диалога с текущими цветом, картинкой и прозрачностью. */
@Composable
private fun PanelPreview() {
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).clip(RoundedCornerShape(20.dp))) {
        Backdrop(LocalLook.current)
        PanelTheme {
            Column(Modifier.padding(16.dp).fillMaxWidth().sheetSurface().padding(16.dp)) {
                Text("Так выглядит меню", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, fontSize = 16.sp)
                Text("Текст должен читаться на любом фоне.", fontSize = 13.sp, color = LocalContentColor.current.copy(alpha = 0.75f))
            }
        }
    }
}

@Composable
fun LookEditor(onBack: () -> Unit) {
    val vm = LocalVM.current
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val l = vm.data.look
    val pickFont = rememberPickerNamed("*/*") { b, name ->
        if (!vm.addFont(b, name)) Toast.makeText(ctx, tr("Это не шрифт TTF или OTF"), Toast.LENGTH_LONG).show()
    }
    fun upd(n: Look) = vm.update { it.copy(look = n) }
    val pickPanel = rememberPicker("image/*") { b -> upd(l.copy(sheetBg = vm.store.saveImage(scaledBytes(b, 1200, png = false), "jpg"))) }
    val pick = rememberPicker("image/*") { b -> upd(l.copy(wallpaper = vm.store.saveImage(scaledBytes(b, 1600, png = false), "jpg"), bgMode = 2)) }

    Page("Внешний вид", onBack, actions = { IconBtn(Icons.Filled.Refresh, { upd(Look(lang = l.lang, arch = l.arch)) }) }) {
        LivePreview()

        SectionTitle("ТЕМЫ")
        GButton("Встроенные и мои темы", { nav.push(ScThemes) }, Modifier.fillMaxWidth(), primary = true, icon = Icons.Filled.Palette)

        SectionTitle("ЯЗЫК")
        Choice(listOf("Авто", "English", "Русский"), listOf("auto", "en", "ru").indexOf(l.lang).coerceAtLeast(0)) {
            upd(l.copy(lang = listOf("auto", "en", "ru")[it]))
        }

        SectionTitle("ТЕМА")
        GSwitch("Тёмная тема", l.dark) { upd(l.copy(dark = it)) }
        if (l.arch) GButton("Выключить тему Arch Linux", { upd(l.copy(arch = false)) }, Modifier.fillMaxWidth().padding(vertical = 4.dp), icon = Icons.Filled.Refresh)
        GSwitch("Авто-градиент из аватарки персонажа", l.autoGradient) { upd(l.copy(autoGradient = it)) }
        Text("В чате цвета фона и акценты подбираются по аватарке персонажа и плавно меняются.", fontSize = 11.sp,
            color = LocalContentColor.current.copy(alpha = 0.55f))

        SectionTitle("ЦВЕТА")
        ColorChoice("Акцент 1", l.accent, ACCENTS) { upd(l.copy(accent = it)) }
        ColorChoice("Акцент 2", l.accent2, ACCENTS) { upd(l.copy(accent2 = it)) }
        Text("Если включён авто-градиент, в чате он перекрывает эти цвета.", fontSize = 11.sp, color = LocalContentColor.current.copy(alpha = 0.55f))

        SectionTitle("ФОН")
        Choice(listOf("Градиент", "Однотонный", "Обои"), l.bgMode) { upd(l.copy(bgMode = it)) }
        if (l.bgMode == 0) GSwitch("Анимация градиента", l.animatedBg) { upd(l.copy(animatedBg = it)) }
        if (l.bgMode == 1) {
            ColorChoice("Цвет фона", if (l.solidBg == 0L) 0xFF0B0B10 else l.solidBg, SOLIDS) { upd(l.copy(solidBg = it)) }
        }
        if (l.bgMode == 2) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GButton("Выбрать фон", pick, Modifier.weight(1f), icon = Icons.Filled.Image)
                if (l.wallpaper.isNotBlank()) GButton("Убрать фон", { upd(l.copy(wallpaper = "", bgMode = 0)) }, Modifier.weight(1f))
            }
            if (l.wallpaper.isNotBlank()) {
                GSlider("Размытие фона", l.bgBlur.toFloat(), 0f..60f, { upd(l.copy(bgBlur = it.toInt())) }, { "${it.toInt()} dp" })
                GSlider("Затемнение фона", l.bgDim, 0f..0.8f, { upd(l.copy(bgDim = it)) })
            } else {
                Text("Сначала выбери изображение: размытие и затемнение применяются к нему.", fontSize = 11.sp, color = LocalContentColor.current.copy(alpha = 0.55f))
            }
            Text("Фон не включает Liquid Glass — стиль панелей настраивается отдельно.", fontSize = 11.sp, color = LocalContentColor.current.copy(alpha = 0.55f))
        }

        SectionTitle("LIQUID GLASS")
        GSwitch("Liquid Glass", !l.minimal()) { upd(l.copy(style = if (it) "glass" else "minimal")) }
        Text("Liquid Glass включается только здесь и не зависит от фона.", fontSize = 11.sp, color = LocalContentColor.current.copy(alpha = 0.55f))
        GSlider("Прозрачность стекла", l.glassAlpha, 0.02f..0.6f, { upd(l.copy(glassAlpha = it)) })
        GSlider("Непрозрачность меню и диалогов", l.sheetAlpha, 0.3f..1f, { upd(l.copy(sheetAlpha = it)) }, { "${(it * 100).toInt()}%" })
        GSwitch("Подложка меню в цвет акцента", l.sheetAccent) { upd(l.copy(sheetAccent = it)) }

        SectionTitle("ПЛАШКИ МЕНЮ И ДИАЛОГОВ")
        ColorChoice("Свой цвет", if (l.sheetColor == 0L) 0xFF1C1B22 else l.sheetColor, PANEL_COLORS) { upd(l.copy(sheetColor = it)) }
        if (l.sheetColor != 0L) GButton("Цвет по умолчанию", { upd(l.copy(sheetColor = 0L)) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Refresh)
        Text("Своя картинка на фон плашек", fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp), color = LocalContentColor.current.copy(alpha = 0.6f))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GButton("Выбрать картинку", pickPanel, Modifier.weight(1f), icon = Icons.Filled.Image)
            if (l.sheetBg.isNotBlank()) GButton("Убрать", { upd(l.copy(sheetBg = "")) }, Modifier.weight(1f))
        }
        if (l.sheetBg.isNotBlank()) GSlider("Затемнение картинки плашек", l.sheetBgDim, 0f..0.9f, { upd(l.copy(sheetBgDim = it)) }, { "${(it * 100).toInt()}%" })
        Text("Ползунок «Непрозрачность меню и диалогов» управляет и цветом, и картинкой. Текст подстраивается под светлую или тёмную плашку.", fontSize = 11.sp,
            color = LocalContentColor.current.copy(alpha = 0.55f))
        PanelPreview()
        GSlider("Яркость края", l.glassBorder, 0f..1f, { upd(l.copy(glassBorder = it)) })
        GSlider("Скругление панелей", l.corner.toFloat(), 4f..40f, { upd(l.copy(corner = it.toInt())) }, { "${it.toInt()} dp" })

        SectionTitle("НИЖНЯЯ ПАНЕЛЬ")
        var pv by remember { mutableIntStateOf(0) }
        Dock(pv, inset = 0) { pv = it }
        Text("Положение", fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f))
        Choice(listOf("Снизу", "Сверху"), l.dockPos) { upd(l.copy(dockPos = it)) }
        Text("Форма", fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f))
        Choice(listOf("Компактная", "На всю ширину"), if (l.barCompact) 0 else 1) { upd(l.copy(barCompact = it == 0)) }
        Text("Индикатор", fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f))
        Choice(listOf("Капсула", "Линия"), l.dockIndicator) { upd(l.copy(dockIndicator = it)) }
        GSwitch("Подписи под иконками", l.barLabels) { upd(l.copy(barLabels = it)) }
        GSlider("Размер дока", l.dockScale, 0.8f..1.3f, { upd(l.copy(dockScale = it)) })
        GSlider("Прозрачность дока", l.dockAlpha, 0.02f..0.6f, { upd(l.copy(dockAlpha = it)) })
        GSlider("Скорость анимаций", l.animSpeed, 0.5f..2f, { upd(l.copy(animSpeed = it)) }, { "×%.1f".format(it) })

        SectionTitle("СООБЩЕНИЯ")
        GSlider("Размер текста", l.msgFont.toFloat(), 12f..24f, { upd(l.copy(msgFont = it.toInt())) }, { "${it.toInt()} sp" })
        Choice(listOf("Без засечек", "С засечками", "Моноширинный", "Свой шрифт"), l.fontFamily) { upd(l.copy(fontFamily = it)) }
        if (l.fontFamily == 3) {
            vm.data.fonts.forEach { f ->
                val sel = l.fontId == f.id
                Glass(Modifier.fillMaxWidth().padding(vertical = 3.dp), alpha = if (sel) 0.30f else 0.10f, onClick = { upd(l.copy(fontFamily = 3, fontId = f.id)) }) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(raw(f.name), fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                            Text(raw("Aa Привет, Hello 123"), fontSize = 16.sp, fontFamily = Fonts.family(f.id), maxLines = 1)
                            if (!Fonts.exists(f.id)) Text("Файла шрифта нет: импортируй его заново", fontSize = 11.sp, color = Color(0xFFFF6B6B))
                        }
                        if (sel) Icon(Icons.Filled.CheckCircle, null, tint = Color(l.accent))
                        IconBtn(Icons.Filled.Delete, { vm.deleteFont(f.id) }, size = 36.dp)
                    }
                }
            }
        }
        GButton("Импорт шрифта (.ttf / .otf)", pickFont, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Filled.Add)
        Text("Шрифт хранится в приложении. В бэкап и в файлы тем он не входит.", fontSize = 11.sp, color = LocalContentColor.current.copy(alpha = 0.55f))
        GSlider("Скругление пузырей", l.bubbleCorner.toFloat(), 4f..32f, { upd(l.copy(bubbleCorner = it.toInt())) }, { "${it.toInt()} dp" })
        GSwitch("«Хвостик» у пузыря", l.bubbleTail) { upd(l.copy(bubbleTail = it)) }
        GSlider("Ширина пузыря", l.chatWidth.toFloat(), 220f..520f, { upd(l.copy(chatWidth = it.toInt())) }, { "${it.toInt()} dp" })
        GSlider("Расстояние между сообщениями", l.gap.toFloat(), 2f..28f, { upd(l.copy(gap = it.toInt())) }, { "${it.toInt()} dp" })
        GSlider("Пузырь: ты", l.bubbleUserAlpha, 0.02f..0.7f, { upd(l.copy(bubbleUserAlpha = it)) })
        GSlider("Пузырь: персонаж", l.bubbleBotAlpha, 0.02f..0.7f, { upd(l.copy(bubbleBotAlpha = it)) })
        GSwitch("Показывать время", l.showTime) { upd(l.copy(showTime = it)) }
        GSwitch("Анимации сообщений", l.msgAnim) { upd(l.copy(msgAnim = it)) }
        GSwitch("Прокручивать за текстом при стриминге", l.streamFollow) { upd(l.copy(streamFollow = it)) }

        SectionTitle("ИНДИКАТОР ПРОКРУТКИ")
        GSwitch("Показывать индикатор глубины", l.scrollBar) { upd(l.copy(scrollBar = it)) }
        if (l.scrollBar) {
            GSwitch("Прятать, когда чат не движется", l.scrollBarHide) { upd(l.copy(scrollBarHide = it)) }
            GSlider("Толщина", l.scrollBarWidth.toFloat(), 2f..10f, { upd(l.copy(scrollBarWidth = it.toInt())) }, { "${it.toInt()} dp" })
            GSlider("Непрозрачность", l.scrollBarAlpha, 0.1f..1f, { upd(l.copy(scrollBarAlpha = it)) }, { "${(it * 100).toInt()}%" })
            ColorChoice("Цвет (по умолчанию — акцент)", if (l.scrollBarColor == 0L) l.accent else l.scrollBarColor, ACCENTS) { upd(l.copy(scrollBarColor = it)) }
            if (l.scrollBarColor != 0L) GButton("Цвет по умолчанию", { upd(l.copy(scrollBarColor = 0L)) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Refresh)
            Text("Полоску у правого края чата можно тянуть: быстрая прокрутка с номером сообщения.", fontSize = 11.sp, color = LocalContentColor.current.copy(alpha = 0.55f))
        }

        SectionTitle("АВАТАРКИ")
        GSwitch("Показывать в чате", l.showAvatars) { upd(l.copy(showAvatars = it)) }
        Choice(listOf("Круг", "Скруглённый", "Квадрат"), l.avatarShape) { upd(l.copy(avatarShape = it)) }
        GSlider("Размер", l.avatarSize.toFloat(), 24f..64f, { upd(l.copy(avatarSize = it.toInt())) }, { "${it.toInt()} dp" })

        SectionTitle("ЭМОЦИИ БОТА")
        GSwitch("Показывать эмоции", l.showEmotions) { upd(l.copy(showEmotions = it)) }
        if (l.showEmotions) {
            Choice(listOf("По тексту (локально)", "Тег от модели"), l.emotionMode) { upd(l.copy(emotionMode = it)) }
            Text(
                if (l.emotionMode == 0) "Эмоция определяется по словам и действиям в *звёздочках*, без лишних запросов. Бейдж над сообщением и цветная рамка аватарки."
                else "К каждому запросу добавляется инструкция, и модель сама пишет тег [emotion: x] в конце ответа. Точнее, но чуть дороже по токенам. Тег скрывается.",
                fontSize = 11.sp, color = LocalContentColor.current.copy(alpha = 0.55f),
            )
        }

        SectionTitle("ТЕКСТ ИНТЕРФЕЙСА")
        GSlider("Общий масштаб шрифта", l.fontScale, 0.8f..1.4f, { upd(l.copy(fontScale = it)) })
    }
}
