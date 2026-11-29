package app.glasstavern

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private val FAINT: Color @Composable get() = LocalContentColor.current.copy(alpha = 0.6f)
private val RED = Color(0xFFFF5B5B)

private fun sideName(heads: Boolean) = if (heads) "Орёл" else "Решка"
private fun outcomeName(heads: Boolean) = if (heads) "действие не удаётся" else "действие удаётся"
private fun pct(n: Int, total: Int) = if (total == 0) "0%" else "%.1f%%".format(n * 100.0 / total)

// ------------------------------------------------------------------ панель в менеджере плагинов

@Composable
fun CoinPanel() {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    val man = CoinPlugin.manifest
    fun s(k: String) = vm.pluginSetting(man, k)
    val stored = listOf("pHeads", "pTails", "outHeads", "outTails", "oocHeads", "oocTails", "historyMax").map { s(it) }
    // черновик пересоздаётся, когда сохранённые значения меняются снаружи (например, «Сбросить настройки плагина»)
    var dh by remember(stored) { mutableStateOf(stored[0]) }
    var dt by remember(stored) { mutableStateOf(stored[1]) }
    var doh by remember(stored) { mutableStateOf(stored[2]) }
    var dot by remember(stored) { mutableStateOf(stored[3]) }
    var dch by remember(stored) { mutableStateOf(stored[4]) }
    var dct by remember(stored) { mutableStateOf(stored[5]) }
    var dhm by remember(stored) { mutableStateOf(stored[6]) }
    var confirmStats by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var shownCount by remember { mutableStateOf(15) }
    val cfg = CoinPlugin.cfg(vm)

    val hm = dhm.trim().toIntOrNull()
    val err: String? = CoinLogic.validate(dh, dt) ?: if (hm == null || hm !in 10..1000) "История: число от 10 до 1000" else null
    val dirty = listOf(dh, dt, doh, dot, dch, dct, dhm) != stored

    Column {
        // ---- статистика
        SectionTitle("Статистика")
        CoinStatsView(expanded = true)
        GButton("Сбросить статистику", { confirmStats = true }, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Filled.Refresh)

        // ---- настройки с проверкой перед сохранением
        SectionTitle("Вероятности")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) {
                Field("Орёл, %", dh, { v -> dh = v; CoinLogic.parsePct(v)?.let { dt = CoinLogic.fmt(Math.round((100.0 - it) * 1000) / 1000.0) } }, number = true)
            }
            Box(Modifier.weight(1f)) {
                Field("Решка, %", dt, { v -> dt = v; CoinLogic.parsePct(v)?.let { dh = CoinLogic.fmt(Math.round((100.0 - it) * 1000) / 1000.0) } }, number = true)
            }
        }
        Text("Орёл: действие не удаётся. Решка: действие удаётся. Сумма должна быть 100%.", fontSize = 12.sp, color = FAINT)
        if (err != null) Text(err, fontSize = 12.sp, color = RED, modifier = Modifier.padding(top = 4.dp))

        SectionTitle("Исходы и инструкции для ИИ")
        Field("Описание исхода: орёл", doh, { doh = it }, lines = 2, maxLines = 6)
        Field("Описание исхода: решка", dot, { dot = it }, lines = 2, maxLines = 6)
        Field("Шаблон OOC: орёл", dch, { dch = it }, lines = 3, maxLines = 8)
        Field("Шаблон OOC: решка", dct, { dct = it }, lines = 3, maxLines = 8)
        Text("В шаблонах работают {{result}} (HEADS/TAILS), {{outcome}} (описание исхода), {{user}} и {{char}}. Пустое поле = значение по умолчанию. Если в шаблоне нет метки [OOC:], она добавится сама.",
            fontSize = 12.sp, color = FAINT)
        Field("Максимум записей истории (10–1000)", dhm, { dhm = it }, number = true)
        GButton("Сохранить", {
            if (err != null) Toast.makeText(ctx, tr(err), Toast.LENGTH_LONG).show()
            else {
                val h = CoinLogic.parsePct(dh) ?: 50.0
                vm.setPluginSettings(CoinPlugin.ID, mapOf(
                    "pHeads" to CoinLogic.fmt(h), "pTails" to CoinLogic.fmt(Math.round((100.0 - h) * 1000) / 1000.0),
                    "outHeads" to doh.trim(), "outTails" to dot.trim(), "oocHeads" to dch.trim(), "oocTails" to dct.trim(),
                    "historyMax" to (hm ?: 100).toString(),
                ))
                Toast.makeText(ctx, tr("Сохранено"), Toast.LENGTH_SHORT).show()
            }
        }, Modifier.fillMaxWidth().padding(top = 6.dp), primary = dirty && err == null)

        SectionTitle("Анимация")
        GSwitch("Анимация броска", cfg.anim) { vm.setPluginSetting(CoinPlugin.ID, "anim", it.toString()) }
        if (cfg.anim) GSlider("Длительность", cfg.animMs.toFloat(), 300f..4000f,
            { vm.setPluginSetting(CoinPlugin.ID, "animMs", (Math.round(it / 100f) * 100).toString()) }, fmt = { "${it.toInt()} " + tr("мс") })

        // ---- история
        SectionTitle("История")
        val hist = vm.data.coinHistory
        if (hist.isEmpty()) Text("История пуста. Брось монетку в чате: кнопка монетки рядом с кнопкой отправки.", fontSize = 13.sp, color = FAINT)
        else {
            val fmtDate = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            hist.take(shownCount).forEach { r ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 3.dp)) {
                        Text(tr(sideName(r.heads)) + " · " + tr(outcomeName(r.heads)) + (if (r.applied) " · " + tr("отправлено") else ""), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        val who = vm.chat(r.chatId)?.let { c -> vm.character(c.characterId)?.name }
                        Text(raw(fmtDate.format(Date(r.time)) + " · " + CoinLogic.fmt(r.pHeads) + "%" + (if (who != null) " · $who" else "")), fontSize = 11.sp, color = FAINT)
                    }
                    IconBtn(Icons.Filled.Close, { vm.update { d -> d.copy(coinHistory = d.coinHistory.filter { it.id != r.id }) } }, size = 34.dp)
                }
            }
            if (hist.size > shownCount) GButton("Показать ещё", { shownCount += 20 }, Modifier.fillMaxWidth().padding(top = 4.dp))
            GButton("Очистить историю", { confirmClear = true }, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Filled.Delete)
        }
    }
    if (confirmStats) ConfirmDialog("Сбросить статистику?", "Счётчики бросков обнулятся. История и настройки останутся.", {
        vm.resetPluginStats(CoinPlugin.ID); confirmStats = false
    }, { confirmStats = false })
    if (confirmClear) ConfirmDialog("Очистить историю?", "Все записи о бросках будут удалены. Статистика и настройки останутся.", {
        vm.update { it.copy(coinHistory = emptyList()) }; confirmClear = false
    }, { confirmClear = false })
}

// ------------------------------------------------------------------ вкладка в листе плагинов чата

/** Монетка. Ничего не происходит само: бросок только по кнопке, отправка сообщения только твоим действием. */
@Composable
fun CoinFlipper(chatId: String) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    val chat = vm.chat(chatId) ?: return
    val cfg = CoinPlugin.cfg(vm)
    val pending = PluginPending.coinFor(chatId)
    var shown by remember(chatId) { mutableStateOf(pending) }
    var flipping by remember { mutableStateOf(false) }
    val rot = remember { Animatable(if (pending?.heads == false) 180f else 0f) }
    val scope = rememberCoroutineScope()
    // результат, который убрали снаружи (кнопка в строке над полем ввода), не должен оставаться на экране
    val visible = if (!flipping && pending == null) null else shown

    fun doFlip() {
        if (flipping) return
        val r = CoinPlugin.flip(vm, chatId)
        if (r == null) { Toast.makeText(ctx, tr("Не удалось бросить монетку"), Toast.LENGTH_SHORT).show(); return }
        scope.launch {
            flipping = true
            shown = null
            val desired = if (r.heads) 0f else 180f
            if (cfg.anim) {
                rot.snapTo(rot.value % 360f)
                rot.animateTo(4 * 360f + desired, tween(cfg.animMs, easing = FastOutSlowInEasing))
            } else rot.snapTo(desired)
            shown = r
            flipping = false
        }
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Монетка", Modifier.fillMaxWidth(), fontWeight = FontWeight.SemiBold)
        Text(tr("Орёл") + " " + CoinLogic.fmt(cfg.pHeads) + "% · " + tr("Решка") + " " + CoinLogic.fmt(cfg.pTails) + "%", Modifier.fillMaxWidth(), fontSize = 12.sp, color = FAINT)
        Spacer(Modifier.height(12.dp))
        CoinView(rot.value, if (flipping) "…" else null)
        Spacer(Modifier.height(10.dp))
        val r = visible
        if (r != null && !flipping) {
            Text(tr(sideName(r.heads)) + ": " + tr(outcomeName(r.heads)), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            SectionTitle("Что получит ИИ")
            val ooc = CoinPlugin.preview(vm, chat, r)
            Glass(Modifier.fillMaxWidth()) { Text(raw(ooc), Modifier.padding(10.dp), fontSize = 12.sp) }
            Text("Будет добавлено к следующему отправленному сообщению. Твой текст не меняется.", fontSize = 12.sp, color = FAINT, modifier = Modifier.padding(top = 6.dp))
        } else if (!flipping) {
            Text("Напиши действие в поле ввода, брось монетку и отправь сообщение сам.", fontSize = 12.sp, color = FAINT, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GButton(if (r != null) "Бросить ещё раз" else "Бросить монетку", { doFlip() }, Modifier.weight(1f), primary = true)
            if (r != null && !flipping) GButton("Убрать результат", { PluginPending.coin.remove(chatId); shown = null }, Modifier.weight(1f))
        }
    }
}

/** Монета: вращение вокруг горизонтальной оси. Обратную сторону разворачиваем, чтобы надпись читалась. */
@Composable
private fun CoinView(angle: Float, overlay: String?) {
    val a = ((angle % 360f) + 360f) % 360f
    val front = a < 90f || a > 270f
    val gold = Brush.radialGradient(listOf(Color(0xFFFFE08A), Color(0xFFE0A93B), Color(0xFFB07A1C)))
    Box(
        Modifier.size(132.dp).graphicsLayer { rotationX = angle; cameraDistance = 14f * density },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.fillMaxSize().clip(CircleShape).background(gold).border(3.dp, Color(0xFF8A5A10), CircleShape)
                .graphicsLayer { rotationX = if (front) 0f else 180f },
            contentAlignment = Alignment.Center,
        ) {
            Text(overlay ?: if (front) "Орёл" else "Решка", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4A2F05))
        }
    }
}
