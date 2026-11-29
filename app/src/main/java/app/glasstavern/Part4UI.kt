package app.glasstavern

import android.text.format.DateFormat as SysDateFormat
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormat
import java.util.Date

private val FAINT: Color @Composable get() = LocalContentColor.current.copy(alpha = 0.6f)
private val RED = Color(0xFFFF5B5B)
private val GREEN = Color(0xFF4CC38A)
private val AMBER = Color(0xFFFFB04D)

private fun dt(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

@Composable
private fun P4Hint(t: String) = Text(t, fontSize = 12.sp, color = FAINT, modifier = Modifier.padding(vertical = 4.dp))

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp)
        Text(raw(value), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

// ====================================================================== кнопки в поле ввода

/** Кнопки «Монетка» и «Сделка с дьяволом» рядом с отправкой. Скрыты, если плагин выключен. Точка = есть непринятый к отправке результат. */
@Composable
fun ComposerToolButtons(chatId: String, onCoin: () -> Unit, onDevil: () -> Unit) {
    val vm = LocalVM.current
    val coinOn = vm.pluginEnabled(CoinPlugin.ID)
    val devilOn = vm.pluginEnabled(DevilPlugin.ID)
    if (!coinOn && !devilOn) return
    Row(Modifier.padding(end = 6.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (coinOn) ToolBtn(Icons.Filled.MonetizationOn, Color(0xFFE0A93B), PluginPending.coinFor(chatId) != null, onCoin)
        if (devilOn) ToolBtn(Icons.Filled.LocalFireDepartment, Color(0xFFFF6A3D), PluginPending.devilFor(chatId) != null, onDevil)
    }
}

@Composable
private fun ToolBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, marked: Boolean, onClick: () -> Unit) {
    val look = LocalLook.current
    val shape = if (look.arch) RoundedCornerShape(4.dp) else CircleShape
    Box(
        Modifier.size(34.dp).glass(if (look.arch) 4.dp else 50.dp, 0.3f).clip(shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
        if (marked) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(8.dp).background(Color(look.accent), CircleShape))
    }
}

// ====================================================================== монетка: статистика и лист

/** Статистика броска: счётчики, провалы/успехи в числах и процентах, полоса. expanded = + настроенные вероятности и последние результаты. */
@Composable
fun CoinStatsView(expanded: Boolean) {
    val vm = LocalVM.current
    val s = coinStats(vm)
    if (s.total == 0) { Text("Бросков ещё не было.", fontSize = 13.sp, color = FAINT); return }
    Text(tr("Всего бросков") + ": " + s.total, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(8.dp).clip(RoundedCornerShape(50))) {
        if (s.failed > 0) Box(Modifier.weight(s.failed.toFloat()).fillMaxHeight().background(RED))
        if (s.succeeded > 0) Box(Modifier.weight(s.succeeded.toFloat()).fillMaxHeight().background(GREEN))
    }
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(tr("Провалы (орёл)") + ": " + s.failed, fontSize = 13.sp, color = RED, fontWeight = FontWeight.Medium)
            Text(tr("Доля провалов") + ": " + pctText(s.failPct), fontSize = 12.sp, color = FAINT)
        }
        Column(Modifier.weight(1f)) {
            Text(tr("Успехи (решка)") + ": " + s.succeeded, fontSize = 13.sp, color = GREEN, fontWeight = FontWeight.Medium)
            Text(tr("Доля успехов") + ": " + pctText(s.okPct), fontSize = 12.sp, color = FAINT)
        }
    }
    if (expanded) {
        val cfg = CoinPlugin.cfg(vm)
        Spacer(Modifier.height(4.dp))
        StatRow(tr("Орёл") + " / " + tr("Решка"), s.heads.toString() + " / " + s.tails)
        StatRow(tr("использовано в сообщениях"), vm.pluginStat(CoinPlugin.ID, "stat.applied").toString())
        StatRow(tr("Настроено"), CoinLogic.fmt(cfg.pHeads) + "% / " + CoinLogic.fmt(cfg.pTails) + "%")
        val last = vm.data.coinHistory.take(12)
        if (last.isNotEmpty()) {
            Text("Последние результаты", fontSize = 12.sp, color = FAINT, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                last.forEach { r ->
                    Text(raw(if (r.heads) "✗" else "✓"), Modifier.clip(CircleShape).background((if (r.heads) RED else GREEN).copy(alpha = 0.25f)).padding(horizontal = 8.dp, vertical = 2.dp),
                        fontSize = 12.sp, color = if (r.heads) RED else GREEN)
                }
            }
        }
    }
}

@Composable
private fun CoinQuickProb() {
    val vm = LocalVM.current
    val cfg = CoinPlugin.cfg(vm)
    var h by remember(cfg.pHeads) { mutableStateOf(CoinLogic.fmt(cfg.pHeads)) }
    val t = CoinLogic.parsePct(h)?.let { CoinLogic.fmt(Math.round((100.0 - it) * 1000) / 1000.0) } ?: ""
    val err = CoinLogic.validate(h, t.ifBlank { "x" })
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) { Field("Орёл (провал), %", h, { h = it }, number = true) }
        Text(raw(tr("Решка (успех)") + ": " + (if (t.isBlank()) "—" else "$t%")), Modifier.weight(1f), fontSize = 13.sp)
        GButton("Сохранить", {
            if (err == null) vm.setPluginSettings(CoinPlugin.ID, mapOf("pHeads" to CoinLogic.fmt(CoinLogic.parsePct(h) ?: 50.0), "pTails" to t))
        }, primary = err == null && h != CoinLogic.fmt(cfg.pHeads))
    }
    if (err != null) Text(err, fontSize = 12.sp, color = RED)
}

/** Лист монетки: статистика сверху (всегда видна), бросок, предпросмотр OOC, вероятность и сброс статистики. */
@Composable
fun CoinSheet(chatId: String, onDismiss: () -> Unit) {
    val vm = LocalVM.current
    var more by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    Sheet(onDismiss) {
        Column(Modifier.heightIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Glass(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Статистика", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        IconBtn(if (more) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, { more = !more }, size = 34.dp)
                    }
                    CoinStatsView(expanded = more)
                    if (more) {
                        CoinQuickProb()
                        GButton("Сбросить статистику", { confirmReset = true }, Modifier.fillMaxWidth().padding(top = 4.dp), icon = Icons.Filled.Refresh)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            CoinFlipper(chatId)
        }
    }
    if (confirmReset) ConfirmDialog("Сбросить статистику?", "Счётчики бросков обнулятся. История и настройки останутся.", {
        vm.resetPluginStats(CoinPlugin.ID); confirmReset = false
    }, { confirmReset = false })
}

// ====================================================================== «Сделка с дьяволом»: лист в чате

@Composable
fun DevilSheet(chatId: String, onDismiss: () -> Unit) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    val chat = vm.chat(chatId) ?: return
    val cfg = DevilPlugin.cfg(vm)
    val pend = PluginPending.devilFor(chatId)
    val custom = vm.data.devilCustom
    val ch = vm.character(chat.characterId)
    val persona = vm.personaFor(chat)
    fun expand(s: String) = if (ch != null) Prompt.macros(s, ch, persona) else s
    var cat by remember { mutableStateOf(pend?.category ?: "complication") }
    var inten by remember { mutableStateOf(pend?.intensity ?: cfg.intensity) }
    var cons by remember { mutableStateOf(pend?.consequence ?: if (cfg.randomStart) expand(DevilLogic.pick("complication", custom)) else "") }
    var edited by remember { mutableStateOf(pend != null) }
    var ooc by remember { mutableStateOf(pend?.ooc ?: "") }
    val auto = DevilPlugin.draft(vm, chat, cat, inten, cons)
    val shown = if (edited) ooc else auto
    val pool = DevilLogic.pool(cat, custom).map { expand(it) }

    Sheet(onDismiss) {
        Column(Modifier.heightIn(max = 680.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Сделка с дьяволом", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            P4Hint("Действие удастся полностью, но история возьмёт за это цену. Сообщение не меняется: инструкция уйдёт ИИ отдельно и только после твоего подтверждения и отправки.")
            ChipRow { DevilLogic.CATS.forEach { c -> Chip(DevilLogic.CAT_NAME[c] ?: c, cat == c) { cat = c } } }
            Spacer(Modifier.height(4.dp))
            ChipRow { DevilLogic.INTENSITIES.forEach { i -> Chip(DevilLogic.INT_NAME[i] ?: i, inten == i) { inten = i } } }
            if (pool.isNotEmpty()) {
                Text("Варианты последствий", Modifier.padding(top = 8.dp), fontSize = 12.sp, color = FAINT)
                pool.take(8).forEach { p ->
                    Text(raw(p), Modifier.fillMaxWidth().padding(vertical = 2.dp).glass(alpha = if (cons == p) 0.3f else 0.08f).clickable { cons = p }.padding(10.dp), fontSize = 12.sp)
                }
            } else if (cat == "custom") P4Hint("Своих последствий пока нет. Напиши последствие ниже и нажми «Сохранить как своё».")
            Field("Последствие", cons, { cons = it }, lines = 2, maxLines = 6)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GButton("Случайное", {
                    val p = DevilLogic.pick(cat, custom)
                    if (p.isBlank()) Toast.makeText(ctx, tr("В этой категории нет вариантов"), Toast.LENGTH_SHORT).show() else cons = expand(p)
                }, Modifier.weight(1f), icon = Icons.Filled.Casino)
                GButton("Случайная категория", {
                    cat = DevilLogic.randomCategory(custom); cons = expand(DevilLogic.pick(cat, custom))
                }, Modifier.weight(1f), icon = Icons.Filled.Shuffle)
            }
            GButton("Сохранить как своё", {
                val t = cons.trim()
                if (t.isBlank()) Toast.makeText(ctx, tr("Выбери или напиши последствие"), Toast.LENGTH_SHORT).show()
                else if (custom.none { it.category == cat && it.text.trim() == t }) {
                    vm.update { d -> d.copy(devilCustom = d.devilCustom + DevilCustom(category = cat, text = t)) }
                    Toast.makeText(ctx, tr("Сохранено"), Toast.LENGTH_SHORT).show()
                }
            }, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Filled.Add)
            SectionTitle("Инструкция для ИИ (можно править)")
            Field("OOC-инструкция", shown, { ooc = it; edited = true }, lines = 5, maxLines = 12)
            if (edited) GButton("Вернуть автоматический текст", { edited = false; ooc = "" }, Modifier.fillMaxWidth(), icon = Icons.Filled.Refresh)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (pend != null) GButton("Убрать сделку", { PluginPending.devil.remove(chatId); onDismiss() }, Modifier.weight(1f))
                GButton("Применить к следующему сообщению", {
                    val err = DevilPlugin.confirm(vm, chatId, cat, inten, cons, shown)
                    if (err != null) Toast.makeText(ctx, tr(err), Toast.LENGTH_LONG).show()
                    else { Toast.makeText(ctx, tr("Сделка выбрана. Напиши сообщение и отправь его сам."), Toast.LENGTH_LONG).show(); onDismiss() }
                }, Modifier.weight(2f), primary = true)
            }
        }
    }
}

// ====================================================================== «Сделка с дьяволом»: панель в менеджере плагинов

@Composable
fun DevilPanel() {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    val man = DevilPlugin.manifest
    val stored = listOf(vm.pluginSetting(man, "template"), vm.pluginSetting(man, "historyMax"))
    var dTemplate by remember(stored) { mutableStateOf(stored[0]) }
    var dMax by remember(stored) { mutableStateOf(stored[1]) }
    var confirmStats by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val tpl = dTemplate.ifBlank { DevilPlugin.DEF_TEMPLATE }
    val mx = dMax.trim().toIntOrNull()
    val err: String? = if (!tpl.contains("{{consequence}}")) "Шаблон должен содержать {{consequence}}" else if (mx == null || mx !in 10..1000) "История: число от 10 до 1000" else null
    val cfg = DevilPlugin.cfg(vm)

    Column {
        SectionTitle("Статистика")
        val used = vm.pluginStat(DevilPlugin.ID, "stat.used")
        if (used == 0) Text("Сделок ещё не было.", fontSize = 13.sp, color = FAINT)
        else {
            StatRow(tr("Отправлено сделок"), used.toString())
            DevilLogic.CATS.forEach { c ->
                val n = vm.pluginStat(DevilPlugin.ID, "stat.cat.$c")
                if (n > 0) StatRow(tr(DevilLogic.CAT_NAME[c] ?: c), n.toString())
            }
            DevilLogic.INTENSITIES.forEach { i ->
                val n = vm.pluginStat(DevilPlugin.ID, "stat.int.$i")
                if (n > 0) StatRow(tr("Интенсивность") + ": " + tr(DevilLogic.INT_NAME[i] ?: i), n.toString())
            }
        }
        GButton("Сбросить статистику", { confirmStats = true }, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Filled.Refresh)

        SectionTitle("Настройки")
        GSwitch("Подбирать случайное последствие при открытии", cfg.randomStart) { vm.setPluginSetting(DevilPlugin.ID, "randomStart", it.toString()) }
        Text("Интенсивность по умолчанию", fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        ChipRow { DevilLogic.INTENSITIES.forEach { i -> Chip(DevilLogic.INT_NAME[i] ?: i, cfg.intensity == i) { vm.setPluginSetting(DevilPlugin.ID, "intensity", DevilLogic.INT_NAME[i] ?: "умеренная") } } }
        Field("Шаблон OOC-инструкции", dTemplate, { dTemplate = it }, lines = 6, maxLines = 14)
        Text("В шаблоне работают {{consequence}}, {{category}}, {{intensity}}, {{severity}}, {{user}} и {{char}}. Пустое поле = значение по умолчанию. Если в шаблоне нет метки [OOC:], она добавится сама.",
            fontSize = 12.sp, color = FAINT)
        Field("Максимум записей истории (10–1000)", dMax, { dMax = it }, number = true)
        if (err != null) Text(err, fontSize = 12.sp, color = RED)
        GButton("Сохранить", {
            if (err != null) Toast.makeText(ctx, tr(err), Toast.LENGTH_LONG).show()
            else { vm.setPluginSettings(DevilPlugin.ID, mapOf("template" to dTemplate.trim(), "historyMax" to (mx ?: 100).toString())); Toast.makeText(ctx, tr("Сохранено"), Toast.LENGTH_SHORT).show() }
        }, Modifier.fillMaxWidth().padding(top = 6.dp), primary = err == null && listOf(dTemplate, dMax) != stored)

        SectionTitle("Свои последствия")
        val custom = vm.data.devilCustom
        if (custom.isEmpty()) P4Hint("Своих последствий нет. Их можно сохранить из окна сделки в чате.")
        custom.forEach { c ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 3.dp)) {
                    Text(raw(c.text), fontSize = 13.sp, maxLines = 3)
                    Text(DevilLogic.CAT_NAME[c.category] ?: c.category, fontSize = 11.sp, color = FAINT)
                }
                IconBtn(Icons.Filled.Close, { vm.update { d -> d.copy(devilCustom = d.devilCustom.filter { it.id != c.id }) } }, size = 34.dp)
            }
        }

        SectionTitle("История")
        val hist = vm.data.devilHistory
        if (hist.isEmpty()) P4Hint("История пуста. Здесь появляются только сделки, отправленные вместе с сообщением.")
        hist.take(15).forEach { r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 3.dp)) {
                    Text(raw(r.consequence), fontSize = 13.sp, maxLines = 3)
                    val who = vm.chat(r.chatId)?.let { c -> vm.character(c.characterId)?.name }
                    Text(raw(tr(DevilLogic.CAT_NAME[r.category] ?: r.category) + " · " + tr(DevilLogic.INT_NAME[r.intensity] ?: r.intensity) + " · " + dt(r.time) + (if (who != null) " · $who" else "")), fontSize = 11.sp, color = FAINT)
                }
                IconBtn(Icons.Filled.Close, { vm.update { d -> d.copy(devilHistory = d.devilHistory.filter { it.id != r.id }) } }, size = 34.dp)
            }
        }
        if (hist.isNotEmpty()) GButton("Очистить историю", { confirmClear = true }, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Filled.Delete)
    }
    if (confirmStats) ConfirmDialog("Сбросить статистику?", "Счётчики сделок обнулятся. История, свои последствия и настройки останутся.", {
        vm.resetPluginStats(DevilPlugin.ID); confirmStats = false
    }, { confirmStats = false })
    if (confirmClear) ConfirmDialog("Очистить историю?", "Все записи о сделках будут удалены. Статистика и настройки останутся.", {
        vm.update { it.copy(devilHistory = emptyList()) }; confirmClear = false
    }, { confirmClear = false })
}

// ====================================================================== «Сводка истории»

@Composable
fun StoryPanel() {
    val vm = LocalVM.current
    val man = StoryPlugin.manifest
    val cfg = StoryPlugin.cfg(vm)
    fun set(k: String, v: String) = vm.setPluginSetting(StoryPlugin.ID, k, v)
    var confirmStats by remember { mutableStateOf(false) }
    val gens = vm.pluginStat(StoryPlugin.ID, "stat.generated")
    Column {
        SectionTitle("Статистика")
        StatRow(tr("Создано сводок"), gens.toString())
        StatRow(tr("из них автоматически"), vm.pluginStat(StoryPlugin.ID, "stat.auto").toString())
        StatRow(tr("Чатов со сводкой"), vm.data.chats.count { it.summary.text.isNotBlank() }.toString())
        GButton("Сбросить статистику", { confirmStats = true }, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Filled.Refresh)
        P4Hint("Сводка открывается в чате: кнопка плагинов рядом с полем ввода → «Сводка истории», или Настройки чата.")

        SectionTitle("Настройки")
        GSwitch("Создавать сводку автоматически", cfg.auto) { set("auto", it.toString()) }
        if (cfg.auto) {
            Field("Интервал: новых сообщений для автосводки", vm.pluginSetting(man, "interval"), { set("interval", it) }, number = true)
            P4Hint("От 5 до 500. Автосводка создаётся не чаще, чем раз в указанное число новых сообщений, и не повторяется после сбоя.")
        }
        Field("Сколько последних сообщений учитывать", vm.pluginSetting(man, "window"), { set("window", it) }, number = true)
        Text("Формат сводки", fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        ChipRow { listOf(StoryLogic.FORMAT_STRUCT, StoryLogic.FORMAT_COMPACT).forEach { f -> Chip(f, cfg.format == f) { set("format", f) } } }
        Field("Свой промпт сводки", vm.pluginSetting(man, "prompt"), { set("prompt", it) }, lines = 4, maxLines = 10)
        P4Hint("Пусто = промпт по умолчанию. Работают {{char}} и {{user}}. Разделы и правила («не выдумывать», пометка (?)) добавляются автоматически.")
        GSwitch("Добавлять сводку в контекст ИИ", cfg.inject) { set("inject", it.toString()) }
        SectionTitle("Разделы сводки")
        StoryLogic.SECTIONS.forEachIndexed { i, s ->
            val key = "sec" + (i + 1)
            GSwitch(s.second, vm.pluginSetting(man, key) != "false") { set(key, it.toString()) }
        }
    }
    if (confirmStats) ConfirmDialog("Сбросить статистику?", "Счётчики сводок обнулятся. Сами сводки и настройки останутся.", {
        vm.resetPluginStats(StoryPlugin.ID); confirmStats = false
    }, { confirmStats = false })
}

@Composable
fun SummaryScreen(chatId: String, onBack: () -> Unit) {
    val vm = LocalVM.current
    val chat = vm.chat(chatId)
    if (chat == null) { LaunchedEffect(Unit) { onBack() }; return }
    val sum = chat.summary
    val on = vm.pluginEnabled(StoryPlugin.ID)
    val busy = StoryState.busy == chatId
    val otherBusy = StoryState.busy != null && !busy
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var confirmRegen by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val canGen = on && !busy && !otherBusy && !vm.generating
    val newCount = chat.messages.count { it.num > sum.coveredNum && it.text.isNotBlank() }

    Page("Сводка истории", onBack) {
        if (!on) { P4Hint("Плагин «Сводка истории» выключен. Включи его на вкладке «Плагины»."); return@Page }
        Spacer(Modifier.height(6.dp))
        if (sum.text.isNotBlank()) {
            P4Hint(buildString {
                append(tr("Обновлено")).append(": ").append(dt(sum.updated))
                append(" · ").append(tr("учтены сообщения до")).append(" #").append(sum.coveredNum)
                if (sum.edited) append(" · ").append(tr("правлено вручную"))
            })
        }
        StoryState.error?.let { ErrorBanner(tr(it), { StoryState.error = null }, if (canGen) ({ vm.summarize(chatId, if (sum.text.isBlank()) "regen" else "update") }) else null) }
        if (busy) Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Color(LocalLook.current.accent))
            Spacer(Modifier.width(12.dp))
            Text("Создаю сводку…", fontSize = 14.sp)
        }
        if (vm.generating && !busy) P4Hint("Подожди, пока закончится ответ персонажа.")
        if (otherBusy) P4Hint("Сводка для другого чата ещё создаётся.")

        if (editing) {
            Field("Текст сводки", draft, { draft = it }, lines = 10, maxLines = 30)
            P4Hint("Заголовки разделов начинаются с «## ». Строка с (?) в начале помечена как неточная.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GButton("Отмена", { editing = false }, Modifier.weight(1f))
                GButton("Сохранить", {
                    vm.chatSettings(chatId) { it.copy(summary = it.summary.copy(text = draft.trim(), edited = true, updated = System.currentTimeMillis())) }
                    editing = false
                }, Modifier.weight(1f), primary = true)
            }
        } else if (sum.text.isBlank()) {
            if (!busy) {
                Glass(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.Description, null, Modifier.size(36.dp), tint = FAINT)
                        Text("Сводки ещё нет.", Modifier.padding(top = 8.dp), fontWeight = FontWeight.SemiBold)
                        P4Hint("Сводка собирает из чата только то, что в нём действительно было. Неточное помечается (?).")
                        GButton("Создать сводку", { vm.summarize(chatId, "regen") }, Modifier.fillMaxWidth().padding(top = 6.dp), primary = canGen, icon = Icons.Filled.AutoAwesome)
                    }
                }
            }
        } else {
            StoryLogic.parse(sum.text).forEach { sec ->
                Glass(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        if (sec.heading.isNotBlank()) {
                            val key = StoryLogic.titleKey(sec.heading)
                            Text(if (key != null) key else raw(sec.heading), fontWeight = FontWeight.SemiBold, color = Color(LocalLook.current.accent), fontSize = 14.sp)
                        }
                        sec.lines.forEach { l ->
                            val unsure = StoryLogic.uncertain(l)
                            Text(raw(l), Modifier.padding(top = 3.dp), fontSize = 14.sp, color = if (unsure) AMBER else LocalContentColor.current)
                        }
                    }
                }
            }
            P4Hint("(?) — информация не подтверждена прямо или неточна. Остальное прямо следует из чата.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                GButton("Обновить", { vm.summarize(chatId, "update") }, Modifier.weight(1f), primary = canGen && newCount > 0, icon = Icons.Filled.Refresh)
                GButton("Пересоздать", { if (sum.edited) confirmRegen = true else vm.summarize(chatId, "regen") }, Modifier.weight(1f), icon = Icons.Filled.AutoAwesome)
            }
            if (newCount == 0) P4Hint("Новых сообщений после сводки нет.") else P4Hint(tr("Новых сообщений после сводки") + ": " + newCount)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GButton("Править", { draft = sum.text; editing = true }, Modifier.weight(1f), icon = Icons.Filled.Edit)
                GButton("Очистить", { confirmClear = true }, Modifier.weight(1f), icon = Icons.Filled.Delete)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    if (confirmRegen) ConfirmDialog("Пересоздать сводку?", "Твои правки в сводке будут заменены новым текстом.", { confirmRegen = false; vm.summarize(chatId, "regen") }, { confirmRegen = false })
    if (confirmClear) ConfirmDialog("Очистить сводку?", "Текст сводки этого чата будет удалён. Сообщения не затрагиваются.", {
        vm.chatSettings(chatId) { it.copy(summary = StorySummary()) }; confirmClear = false
    }, { confirmClear = false })
}

// ====================================================================== общая статистика плагинов

@Composable
fun PluginStatsScreen(onBack: () -> Unit) {
    val vm = LocalVM.current
    var confirmAll by remember { mutableStateOf(false) }
    var confirmOne by remember { mutableStateOf<PluginManifest?>(null) }
    var errTick by remember { mutableIntStateOf(0) }
    val plugins = vm.allPlugins()
    val uses = { id: String -> vm.data.plugins[id]?.uses ?: 0 }
    val total = plugins.sumOf { uses(it.id) }
    val errs = remember(errTick) { PluginHealth.all() }

    Page("Статистика плагинов", onBack) {
        Spacer(Modifier.height(6.dp))
        Glass(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(raw(total.toString()), fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Text("Всего активаций плагинов", fontSize = 13.sp, color = FAINT)
                P4Hint("Активация: бросок монетки, сделка, отправленная с сообщением, созданная сводка, использованные заметки. Предпросмотр и повторная отправка не считаются.")
            }
        }

        SectionTitle("ПО ПЛАГИНАМ")
        plugins.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(vertical = 3.dp)) {
                    Text(raw(tr(p.name)), fontSize = 14.sp)
                    Text(if (vm.pluginEnabled(p.id)) "Включён" else "Выключен", fontSize = 11.sp, color = FAINT)
                }
                Text(raw(uses(p.id).toString()), fontWeight = FontWeight.SemiBold)
                IconBtn(Icons.Filled.Refresh, { confirmOne = p }, size = 36.dp)
            }
        }

        SectionTitle("МОНЕТКА")
        CoinStatsView(expanded = false)

        SectionTitle("СДЕЛКА С ДЬЯВОЛОМ")
        val devilUsed = vm.pluginStat(DevilPlugin.ID, "stat.used")
        StatRow(tr("Отправлено сделок"), devilUsed.toString())
        DevilLogic.CATS.forEach { c ->
            val n = vm.pluginStat(DevilPlugin.ID, "stat.cat.$c")
            if (n > 0) StatRow("  " + tr(DevilLogic.CAT_NAME[c] ?: c), n.toString())
        }

        SectionTitle("СВОДКА ИСТОРИИ")
        StatRow(tr("Создано сводок"), vm.pluginStat(StoryPlugin.ID, "stat.generated").toString())
        StatRow(tr("из них автоматически"), vm.pluginStat(StoryPlugin.ID, "stat.auto").toString())

        SectionTitle("ЗАМЕТКИ")
        StatRow(tr("Всего"), vm.data.notes.size.toString())
        StatRow(tr("Использований"), uses(NotesPlugin.ID).toString())
        StatRow(tr("Заметки без персонажа"), vm.orphanNotes().size.toString())

        SectionTitle("СООБЩЕНИЯ")
        val all = vm.data.chats.map { convStats(it) }
        StatRow(tr("Чатов"), all.size.toString())
        StatRow(tr("Всего сообщений"), all.sumOf { it.total }.toString())
        StatRow(tr("Сообщений пользователя"), all.sumOf { it.user }.toString())
        StatRow(tr("Сообщений ИИ"), all.sumOf { it.ai }.toString())

        SectionTitle("АКТИВНОСТЬ ПО ДНЯМ")
        ActivityChart(vm.data.activity)

        SectionTitle("ОШИБКИ ПЛАГИНОВ")
        if (errs.isEmpty()) P4Hint("Ошибок нет.")
        errs.forEach { e ->
            Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text(raw((PluginRegistry.manifest(e.id)?.let { tr(it.name) } ?: e.id) + " · " + e.id), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Text(raw(e.msg), fontSize = 12.sp, color = AMBER)
                Text(raw(dt(e.time) + (if (e.count > 1) " · ×" + e.count else "")), fontSize = 11.sp, color = FAINT)
            }
        }
        if (errs.isNotEmpty()) GButton("Очистить ошибки", { PluginHealth.clear(); errTick++ }, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Filled.Delete)
        P4Hint("В журнале не хранятся ключи и токены. Он ограничен 50 записями.")

        GButton("Сбросить всю статистику", { confirmAll = true }, Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 24.dp), icon = Icons.Filled.Refresh)
    }
    confirmOne?.let { p ->
        ConfirmDialog("Сбросить статистику плагина?", "Счётчики плагина обнулятся. Настройки, заметки, история и сводки останутся.", {
            vm.resetPluginStats(p.id); confirmOne = null
        }, { confirmOne = null })
    }
    if (confirmAll) ConfirmDialog("Сбросить всю статистику?", "Все счётчики и журнал активности обнулятся. Настройки, заметки, история бросков и сделок, сводки и сообщения останутся.", {
        vm.allPlugins().forEach { vm.resetPluginStats(it.id) }
        vm.update { it.copy(activity = emptyMap()) }
        confirmAll = false
    }, { confirmAll = false })
}

@Composable
private fun ActivityChart(activity: Map<String, Map<String, Int>>) {
    val now = System.currentTimeMillis()
    val days = (13 downTo 0).map { Activity.dayKey(now - it * 86_400_000L) }
    val vals = days.map { d -> activity[d].orEmpty().values.sum() }
    val max = (vals.maxOrNull() ?: 0).coerceAtLeast(1)
    if (vals.all { it == 0 }) { P4Hint("Активности за последние 14 дней нет."); return }
    val accent = Color(LocalLook.current.accent)
    Row(Modifier.fillMaxWidth().height(80.dp), verticalAlignment = Alignment.Bottom) {
        vals.forEach { v ->
            Box(Modifier.weight(1f).padding(horizontal = 2.dp).height((if (v == 0) 2f else 4f + 72f * v / max).dp).background(accent.copy(alpha = if (v == 0) 0.2f else 0.85f), RoundedCornerShape(3.dp)))
        }
    }
    Row(Modifier.fillMaxWidth()) {
        Text(raw(days.first().drop(5)), fontSize = 10.sp, color = FAINT, modifier = Modifier.weight(1f))
        Text(raw(vals.sum().toString()), fontSize = 10.sp, color = FAINT)
        Text(raw(days.last().drop(5)), fontSize = 10.sp, color = FAINT, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

// ====================================================================== номера и время сообщений

@Composable
fun MsgInfoScreen(onBack: () -> Unit) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    val meta = vm.data.msgMeta
    val look = vm.data.look
    fun upd(m: MsgMeta) = vm.update { it.copy(msgMeta = m) }
    val sys24 = SysDateFormat.is24HourFormat(ctx)
    val now = System.currentTimeMillis()
    Page("Номера и время сообщений", onBack) {
        Spacer(Modifier.height(6.dp))
        GSwitch("Показывать номера сообщений", meta.showNum) { upd(meta.copy(showNum = it)) }
        GSwitch("Показывать время", look.showTime) { v -> vm.update { it.copy(look = it.look.copy(showTime = v)) } }
        GSwitch("Показывать секунды", meta.seconds) { upd(meta.copy(seconds = it)) }
        GSwitch("Подробный вид: дата и время", meta.detailed) { upd(meta.copy(detailed = it)) }
        Text("Формат часов", Modifier.padding(top = 6.dp), fontSize = 14.sp)
        ChipRow { listOf("auto" to "Как в системе", "24" to "24 часа", "12" to "12 часов").forEach { (k, n) -> Chip(n, meta.clock == k) { upd(meta.copy(clock = k)) } } }
        SectionTitle("Пример")
        Glass(Modifier.fillMaxWidth()) {
            Text(raw(buildString {
                append("#42")
                append(" · ").append(MsgFmt.stamp(meta, now, sys24))
            }), Modifier.padding(14.dp), fontSize = 14.sp)
        }
        P4Hint("Номера и время хранятся в метаданных сообщения, текст не меняется. Номер присваивается один раз, не меняется при свайпах и перегенерации и после удаления сообщений не сдвигается и не используется повторно.")
    }
}

/** Статистика разговора: сообщения, даты. */
@Composable
fun ConversationStatsCard(chat: Chat) {
    val s = convStats(chat)
    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            StatRow(tr("Всего сообщений"), s.total.toString())
            StatRow(tr("Сообщений пользователя"), s.user.toString())
            StatRow(tr("Сообщений ИИ"), s.ai.toString())
            StatRow(tr("Чат создан"), dt(s.created))
            StatRow(tr("Последняя активность"), dt(s.last))
        }
    }
}

/** Что было добавлено к сообщению пользователя (монетка, сделка): метка под пузырём, по нажатию — точный текст, ушедший ИИ. */
@Composable
fun InjectChips(m: Message) {
    val chips = m.inject.filter { it.label.isNotBlank() }
    if (chips.isEmpty()) return
    var open by remember(m.id) { mutableStateOf(false) }
    Column(Modifier.padding(top = 3.dp), horizontalAlignment = Alignment.End) {
        chips.forEach { c ->
            Text(raw(injectLabel(c.label)), Modifier.clip(RoundedCornerShape(50)).background(LocalContentColor.current.copy(alpha = 0.08f))
                .clickable { open = !open }.padding(horizontal = 10.dp, vertical = 3.dp), fontSize = 11.sp, color = FAINT)
            if (open) Text(raw(c.text), Modifier.padding(top = 3.dp, bottom = 3.dp), fontSize = 11.sp, color = FAINT)
        }
    }
}

// ====================================================================== заметки удалённых персонажей

@Composable
fun OrphanNotesCard() {
    val vm = LocalVM.current
    val orphans = vm.orphanNotes()
    var open by remember { mutableStateOf(false) }
    if (orphans.isEmpty()) return
    Glass(Modifier.fillMaxWidth().padding(vertical = 6.dp), tint = AMBER) {
        Column(Modifier.padding(12.dp)) {
            Text(tr("Заметки удалённых персонажей") + ": " + orphans.size, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            P4Hint("Эти заметки были привязаны только к удалённым персонажам. Они сохранены, но никому не доступны, пока ты не назначишь их персонажу, не сделаешь общими или не удалишь.")
            GButton("Разобрать", { open = true }, Modifier.fillMaxWidth(), icon = Icons.Filled.Edit)
        }
    }
    if (open) OrphanNotesDialog { open = false }
}

@Composable
private fun OrphanNotesDialog(onClose: () -> Unit) {
    val vm = LocalVM.current
    val orphans = vm.orphanNotes()
    var delete by remember { mutableStateOf<NoteItem?>(null) }
    var assign by remember { mutableStateOf<NoteItem?>(null) }
    GAlertDialog(
        onDismissRequest = onClose, title = { Text("Заметки удалённых персонажей") },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (orphans.isEmpty()) Text("Все заметки разобраны.", fontSize = 13.sp)
                orphans.forEach { n ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Text(raw(n.label()), fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        Text(raw(n.text.take(120)), fontSize = 12.sp, color = FAINT, maxLines = 3)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Chip("Назначить", false) { assign = n }
                            Chip("Сделать общей", false) { vm.reassignNote(n.id, emptyList()) }
                            Chip("Удалить", false) { delete = n }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClose) { Text("Закрыть") } },
    )
    assign?.let { n ->
        GAlertDialog(
            onDismissRequest = { assign = null }, title = { Text("Назначить персонажу") },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (vm.data.characters.isEmpty()) Text("Персонажей нет.", fontSize = 13.sp)
                    vm.data.characters.forEach { c ->
                        Text(raw(c.name), Modifier.fillMaxWidth().clickable { vm.reassignNote(n.id, listOf(c.id)); assign = null }.padding(vertical = 12.dp), fontSize = 15.sp)
                    }
                }
            },
            confirmButton = {}, dismissButton = { TextButton({ assign = null }) { Text("Отмена") } },
        )
    }
    delete?.let { n ->
        ConfirmDialog("Удалить заметку?", "Заметка будет удалена безвозвратно.", { vm.deleteNote(n.id); delete = null }, { delete = null })
    }
}
