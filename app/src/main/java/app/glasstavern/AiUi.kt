package app.glasstavern

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp


@Composable
private fun Hint(t: String) = Text(t, fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 4.dp))

@Composable
private fun OverrideRow(label: String, on: Boolean, onToggle: (Boolean) -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        GSwitch(label, on, onToggle)
        if (on) content()
    }
}

/** Переопределения параметров генерации; выключенный переключатель = наследовать от уровня выше. */
@Composable
fun GenOverridesEditor(g: GenOverrides, onChange: (GenOverrides) -> Unit) {
    OverrideRow("Своя temperature", g.temperature != null, { onChange(g.copy(temperature = if (it) 0.9 else null)) }) {
        GSlider("Temperature", (g.temperature ?: 0.9).toFloat(), 0f..2f, { onChange(g.copy(temperature = (it * 20).toInt() / 20.0)) })
    }
    OverrideRow("Свой Top P", g.topP != null, { onChange(g.copy(topP = if (it) 1.0 else null)) }) {
        GSlider("Top P", (g.topP ?: 1.0).toFloat(), 0f..1f, { onChange(g.copy(topP = (it * 20).toInt() / 20.0)) })
    }
    OverrideRow("Свой лимит ответа", g.maxTokens != null, { onChange(g.copy(maxTokens = if (it) 800 else null)) }) {
        GSlider("Макс. токенов ответа", (g.maxTokens ?: 800).toFloat(), 64f..8192f, { onChange(g.copy(maxTokens = (it / 32).toInt() * 32)) }, { it.toInt().toString() })
    }
    OverrideRow("Свой размер контекста", g.contextTokens != null, { onChange(g.copy(contextTokens = if (it) 6000 else null)) }) {
        GSlider("Контекст (токенов)", (g.contextTokens ?: 6000).toFloat(), 1000f..200000f, { onChange(g.copy(contextTokens = (it / 500).toInt() * 500)) }, { it.toInt().toString() })
    }
    OverrideRow("Свой режим стриминга", g.stream != null, { onChange(g.copy(stream = if (it) true else null)) }) {
        GSwitch("Стриминг ответа", g.stream ?: true) { onChange(g.copy(stream = it)) }
    }
}

/** Редактор заметки автора. */
@Composable
fun NoteEditor(n: AuthorNote, onChange: (AuthorNote) -> Unit) {
    GSwitch("Заметка включена", n.enabled) { onChange(n.copy(enabled = it)) }
    Field("Текст заметки (макросы {{char}}, {{user}})", n.text, { onChange(n.copy(text = it)) }, lines = 3)
    ChipRow {
        Chip("Перед историей", n.position == 0) { onChange(n.copy(position = 0)) }
        Chip("В чате (на глубине)", n.position != 0) { onChange(n.copy(position = 1)) }
    }
    if (n.position != 0) GSlider("Глубина (сообщений от конца)", n.depth.toFloat(), 0f..30f, { onChange(n.copy(depth = it.toInt())) }, { it.toInt().toString() })
    GSlider("Частота: каждое N-е сообщение пользователя", n.frequency.toFloat(), 1f..20f, { onChange(n.copy(frequency = it.toInt().coerceAtLeast(1))) }, { it.toInt().toString() })
    ChipRow { listOf("system", "user", "assistant").forEach { r -> Chip(r, n.role == r) { onChange(n.copy(role = r)) } } }
}

@Composable
fun GlobalNoteScreen(onBack: () -> Unit) {
    val vm = LocalVM.current
    Page("Заметка автора (общая)", onBack) {
        Hint("Добавляется ко всем чатам. Заметки персонажа и чата добавляются отдельно; одинаковые тексты вставляются один раз.")
        NoteEditor(vm.data.note) { n -> vm.update { it.copy(note = n) } }
    }
}

@Composable
fun ImpersonationScreen(onBack: () -> Unit) {
    val vm = LocalVM.current
    val c = vm.data.imp
    Page("Имперсонация", onBack) {
        Hint("ИИ пишет черновик реплики от лица твоей персоны. Он никогда не отправляется сам: сначала он попадает в поле ввода, где ты его правишь и отправляешь вручную.")
        GSwitch("Включить имперсонацию", c.enabled) { on -> vm.update { it.copy(imp = it.imp.copy(enabled = on)) } }
        Field("Промпт имперсонации", c.prompt, { t -> vm.update { it.copy(imp = it.imp.copy(prompt = t)) } }, lines = 5)
        GButton("Вернуть промпт по умолчанию", { vm.update { it.copy(imp = it.imp.copy(prompt = DEFAULT_IMPERSONATION)) } }, Modifier.fillMaxWidth())
        SectionTitle("Активная персона")
        ChipRow { vm.data.personas.forEach { p -> Chip(raw(p.shown()), vm.persona.id == p.id) { vm.update { it.copy(activePersona = p.id) } } } }
        Hint("Персона конкретного чата выбирается в настройках чата.")
    }
}

/** Настройки разговора: персона, провайдер, модель, параметры, заметка, расход контекста. */
@Composable
fun ChatSettingsScreen(chatId: String, nav: Nav, onBack: () -> Unit) {
    val vm = LocalVM.current
    val chat = vm.chat(chatId)
    val ch = chat?.let { vm.character(it.characterId) }
    if (chat == null || ch == null) { LaunchedEffect(Unit) { onBack() }; return }
    fun upd(f: (Chat) -> Chat) = vm.chatSettings(chatId, f)
    val asm = remember(vm.data, chatId) { vm.assemble(chatId) }
    Page("Настройки чата", onBack) {
        SectionTitle("СТАТИСТИКА РАЗГОВОРА")
        ConversationStatsCard(chat)
        if (vm.pluginEnabled(StoryPlugin.ID)) GButton("Сводка истории", { nav.push(ScSummary(chatId)) }, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Filled.Description)
        ChatProtectBlock(chat, nav)
        SectionTitle("ПЕРСОНА В ЭТОМ ЧАТЕ")
        ChipRow { vm.data.personas.forEach { p -> Chip(raw(p.shown()), vm.personaFor(chat).id == p.id) { upd { it.copy(personaId = p.id) } } } }
        Hint("Смена персоны не затрагивает историю сообщений.")
        SectionTitle("ПРОВАЙДЕР И МОДЕЛЬ")
        ChipRow {
            Chip("Как у персонажа / общий", chat.providerId.isBlank()) { upd { it.copy(providerId = "") } }
            vm.data.providers.forEach { p -> Chip(raw(p.name), chat.providerId == p.id) { upd { it.copy(providerId = p.id) } } }
        }
        Field("Модель для этого чата (пусто = модель провайдера)", chat.model, { t -> upd { it.copy(model = t.trim()) } })
        SectionTitle("ПАРАМЕТРЫ ЭТОГО ЧАТА")
        GenOverridesEditor(chat.gen) { g -> upd { it.copy(gen = g) } }
        SectionTitle("ЗАМЕТКА АВТОРА ЭТОГО ЧАТА")
        NoteEditor(chat.note) { n -> upd { it.copy(note = n) } }
        SectionTitle("КОНТЕКСТ")
        if (asm != null) {
            Text("~${asm.promptTokens} / ${asm.budgetTokens} ток.", fontWeight = FontWeight.Medium)
            Text("В запрос вошло ${asm.historyIncluded} из ${asm.historyTotal} сообщений.", fontSize = 13.sp)
            if (asm.dropped > 0) Text("Старые сообщения (${asm.dropped}) не отправляются модели из-за лимита контекста, но остаются в чате.",
                fontSize = 13.sp, color = Color(0xFFFFB04D))
            if (asm.trimmed.isNotEmpty()) Text(tr("Исключены блоки: ") + raw(asm.trimmed.joinToString(", ")), fontSize = 13.sp, color = Color(0xFFFFB04D))
        }
        Spacer(Modifier.height(8.dp))
        GButton("Предпросмотр итогового промпта", { nav.push(ScPreview(chatId)) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Visibility)
    }
}

private fun roleLabel(r: String) = when (r) { "system" -> "SYSTEM"; "user" -> "USER"; else -> "ASSISTANT" }

/** Предпросмотр: ровно то, что уйдёт в API, и отчёт о блоках. */
@Composable
fun PromptPreviewScreen(chatId: String, onBack: () -> Unit) {
    val vm = LocalVM.current
    var imp by remember { mutableStateOf(false) }
    val asm = remember(vm.data, chatId, imp) { vm.assemble(chatId, imp) }
    Page("Предпросмотр промпта", onBack) {
        if (vm.data.imp.enabled) ChipRow {
            Chip("Обычный ответ", !imp) { imp = false }
            Chip("Имперсонация", imp) { imp = true }
        }
        if (asm == null) { Text("Чат не найден"); return@Page }
        Text("~${asm.promptTokens} / ${asm.budgetTokens} ток. · история: ${asm.historyIncluded}/${asm.historyTotal}", fontSize = 13.sp)
        if (asm.dropped > 0) Text("Старые сообщения (${asm.dropped}) не отправляются модели из-за лимита контекста, но остаются в чате.",
            fontSize = 13.sp, color = Color(0xFFFFB04D))
        SectionTitle("БЛОКИ")
        asm.trace.forEach { t ->
            val st = when (t.status) {
                "ok" -> "✓"; "off" -> "выключен"; "empty" -> "пусто"; "duplicate" -> "дубликат, пропущен"
                "trimmed" -> "исключён (нет места)"; "note-skip" -> "пропущена по частоте"; else -> t.status
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text(raw(t.label), Modifier.weight(1f), fontSize = 13.sp, maxLines = 1)
                Text(if (t.status == "ok") "~${t.tokens} ток." else st, fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f))
            }
        }
        SectionTitle("СООБЩЕНИЯ ЗАПРОСА")
        asm.msgs.forEach { m ->
            Glass(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(10.dp)) {
                    Text(roleLabel(m.role), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(LocalLook.current.accent))
                    Text(raw(m.text), fontSize = 13.sp)
                }
            }
        }
    }
}

/** Панель имперсонации: генерирует черновик, который можно править; в поле ввода он попадает только по кнопке. */
@Composable
fun ImpersonationSheet(chatId: String, onUse: (String) -> Unit, onDismiss: () -> Unit) {
    val vm = LocalVM.current
    val chat = vm.chat(chatId) ?: return
    Sheet({ vm.impStop(); onDismiss() }) {
        Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Имперсонация", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            ChipRow { vm.data.personas.forEach { p -> Chip(raw(p.shown()), vm.personaFor(chat).id == p.id) { vm.chatSettings(chatId) { it.copy(personaId = p.id) } } } }
            Field("Черновик реплики", vm.impText, { vm.impEdit(it) }, lines = 4, maxLines = 10)
            vm.impError?.let { Text(raw(it), fontSize = 12.sp, color = Color(0xFFFF6B6B)) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                if (vm.impBusy) GButton("Стоп", { vm.impStop() }, Modifier.weight(1f), icon = Icons.Filled.Stop)
                else GButton(if (vm.impText.isBlank()) "Сгенерировать" else "Ещё вариант", { vm.impersonate(chatId) }, Modifier.weight(1f), icon = Icons.Filled.Refresh)
                GButton("В поле ввода", { onUse(vm.impText); vm.impReset(); onDismiss() }, Modifier.weight(1f), primary = true, icon = Icons.Filled.Edit)
            }
            if (vm.generating) Text("Подожди, пока закончится ответ персонажа.", fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f))
            Text("Ничего не отправляется автоматически: после вставки ты сам нажимаешь «Отправить».", fontSize = 11.sp, color = LocalContentColor.current.copy(alpha = 0.55f))
            if (vm.impAlts.isNotEmpty()) {
                SectionTitle("ДРУГИЕ ВАРИАНТЫ")
                vm.impAlts.forEach { a ->
                    Text(raw(a), Modifier.fillMaxWidth().glass(alpha = 0.08f).clickableNoRipple { vm.impEdit(a) }.padding(10.dp), fontSize = 13.sp, maxLines = 4)
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}
