package app.glasstavern

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun PromptsTab(nav: Nav) {
    val vm = LocalVM.current
    Column(Modifier.fillMaxSize()) {
        TopBar("Промпты и лорбуки")
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GButton("Заметка автора (общая)", { nav.push(ScNote) }, Modifier.weight(1f), icon = Icons.Filled.EditNote)
                    GButton("Имперсонация", { nav.push(ScImp) }, Modifier.weight(1f), icon = Icons.Filled.Face)
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("ПРЕСЕТЫ (БЛОКИ ПРОМПТА)")
                    Spacer(Modifier.weight(1f))
                    IconBtn(Icons.Filled.Add, { val p = Preset(name = tr("Пресет ${vm.data.presets.size + 1}")); vm.update { it.copy(presets = it.presets + p) }; nav.push(ScPreset(p.id)) })
                }
            }
            items(vm.data.presets, key = { it.id }) { p ->
                val active = vm.preset.id == p.id
                Glass(Modifier.fillMaxWidth(), onClick = { nav.push(ScPreset(p.id)) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(raw(p.name), fontWeight = FontWeight.SemiBold)
                            Text("${p.blocks.count { it.enabled }}/${p.blocks.size} блоков · t=${p.temperature} · ${p.maxTokens} ток.", fontSize = 12.sp,
                                color = LocalContentColor.current.copy(alpha = 0.6f))
                        }
                        IconBtn(if (active) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, { vm.update { it.copy(activePreset = p.id) } })
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("ЛОРБУКИ")
                    Spacer(Modifier.weight(1f))
                    IconBtn(Icons.Filled.Add, { val b = Lorebook(name = tr("Лорбук ${vm.data.lorebooks.size + 1}")); vm.update { it.copy(lorebooks = it.lorebooks + b) }; nav.push(ScLore(b.id)) })
                }
            }
            items(vm.data.lorebooks, key = { it.id }) { b ->
                Glass(Modifier.fillMaxWidth(), onClick = { nav.push(ScLore(b.id)) }) {
                    Column(Modifier.padding(12.dp)) {
                        Text(raw(b.name), fontWeight = FontWeight.SemiBold)
                        Text("${b.entries.size} записей", fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f))
                    }
                }
            }
        }
    }
}

private fun kindHint(k: BlockKind) = when (k) {
    BlockKind.MAIN -> "Основной промпт. Если у персонажа задан свой системный промпт, он заменит этот текст."
    BlockKind.HISTORY -> "Сюда подставляется история чата. Положение блока = положение истории."
    BlockKind.CUSTOM -> "Произвольный текст. Макросы: {{char}}, {{user}}."
    BlockKind.CHAR_INSTR, BlockKind.PERSONA_INSTR -> "Инструкции из карточки. Пусто = как есть; или шаблон с {{value}}."
    else -> "Пусто = вставляется как есть. Или шаблон с {{value}}, например: [Описание {{char}}: {{value}}]"
}

@Composable
fun PresetEditor(id: String, nav: Nav, onBack: () -> Unit) {
    val vm = LocalVM.current
    var p by remember { mutableStateOf(vm.data.presets.firstOrNull { it.id == id } ?: Preset(id = id)) }
    fun upd(n: Preset) {
        p = n
        vm.update { d -> d.copy(presets = if (d.presets.any { it.id == n.id }) d.presets.map { if (it.id == n.id) n else it } else d.presets + n) }
    }
    fun updBlock(b: PromptBlock) = upd(p.copy(blocks = p.blocks.map { if (it.id == b.id) b else it }))
    fun move(i: Int, d: Int) {
        val j = i + d
        if (j !in p.blocks.indices) return
        val l = p.blocks.toMutableList(); val t = l[i]; l[i] = l[j]; l[j] = t
        upd(p.copy(blocks = l))
    }
    var open by remember { mutableStateOf<String?>(null) }

    Page("Пресет", onBack, actions = {
        if (vm.data.presets.size > 1) IconBtn(Icons.Filled.Delete, { vm.update { d -> d.copy(presets = d.presets.filter { it.id != p.id }) }; onBack() })
    }) {
        Field("Название", p.name, { upd(p.copy(name = it)) })
        SectionTitle("ПАРАМЕТРЫ")
        GSlider("Temperature", p.temperature.toFloat(), 0f..2f, { upd(p.copy(temperature = (it * 20).toInt() / 20.0)) })
        GSlider("Top P", p.topP.toFloat(), 0f..1f, { upd(p.copy(topP = (it * 20).toInt() / 20.0)) })
        GSlider("Макс. токенов ответа", p.maxTokens.toFloat(), 64f..4096f, { upd(p.copy(maxTokens = (it / 32).toInt() * 32)) }, { it.toInt().toString() })
        GSlider("Контекст (токенов)", (if (p.contextTokens > 0) p.contextTokens else p.contextChars / 4).toFloat(), 1000f..200000f,
            { upd(p.copy(contextTokens = (it / 500).toInt() * 500)) }, { it.toInt().toString() })
        GSlider("Frequency penalty", p.frequencyPenalty.toFloat(), -2f..2f, { upd(p.copy(frequencyPenalty = (it * 10).toInt() / 10.0)) })
        GSlider("Presence penalty", p.presencePenalty.toFloat(), -2f..2f, { upd(p.copy(presencePenalty = (it * 10).toInt() / 10.0)) })
        GSwitch("Стриминг ответа", p.stream) { upd(p.copy(stream = it)) }

        SectionTitle("БЛОКИ ПРОМПТА (порядок = порядок отправки)")
        p.blocks.forEachIndexed { i, b ->
            Glass(Modifier.fillMaxWidth().padding(vertical = 4.dp), alpha = if (b.enabled) 0.14f else 0.05f) {
                Row(Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Switch(b.enabled, { updBlock(b.copy(enabled = it)) }, Modifier.padding(end = 6.dp))
                    Column(Modifier.weight(1f)) {
                        Text(raw(b.name), fontWeight = FontWeight.Medium, maxLines = 1)
                        Text(b.role, fontSize = 11.sp, color = LocalContentColor.current.copy(alpha = 0.55f))
                    }
                    IconBtn(Icons.Filled.KeyboardArrowUp, { move(i, -1) }, size = 34.dp)
                    IconBtn(Icons.Filled.KeyboardArrowDown, { move(i, 1) }, size = 34.dp)
                    IconBtn(if (open == b.id) Icons.Filled.ExpandLess else Icons.Filled.Edit, { open = if (open == b.id) null else b.id }, size = 34.dp)
                }
                if (open == b.id) Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    Field("Название блока", b.name, { updBlock(b.copy(name = it)) })
                    ChipRow { listOf("system", "user", "assistant").forEach { r -> Chip(r, b.role == r) { updBlock(b.copy(role = r)) } } }
                    GSlider("Приоритет (низкий исключается первым при нехватке контекста)", b.prio().toFloat(), 0f..100f, { updBlock(b.copy(priority = it.toInt())) }, { it.toInt().toString() })
                    if (b.kind != BlockKind.HISTORY) Field("Текст / шаблон", b.content, { updBlock(b.copy(content = it)) }, lines = 3)
                    Text(kindHint(b.kind), fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f))
                    if (b.kind == BlockKind.CUSTOM) {
                        GButton("Удалить блок", { upd(p.copy(blocks = p.blocks.filter { it.id != b.id })) }, Modifier.padding(vertical = 8.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        GButton("Добавить свой блок", {
            val nb = PromptBlock(name = tr("Свой блок"), kind = BlockKind.CUSTOM)
            upd(p.copy(blocks = p.blocks + nb)); open = nb.id
        }, Modifier.fillMaxWidth(), icon = Icons.Filled.Add)
        Spacer(Modifier.height(8.dp))
        val lastChat = vm.data.chats.maxByOrNull { it.updated }
        if (lastChat != null) GButton("Предпросмотр итогового промпта", { nav.push(ScPreview(lastChat.id)) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Visibility)
        Spacer(Modifier.height(8.dp))
        GButton("Дублировать пресет", { vm.duplicatePreset(p.id); onBack() }, Modifier.fillMaxWidth(), icon = Icons.Filled.ContentCopy)
        Spacer(Modifier.height(8.dp))
        GButton("Сбросить блоки по умолчанию", { upd(p.copy(blocks = defaultBlocks())) }, Modifier.fillMaxWidth())
    }
}

@Composable
fun LoreEditor(id: String, onBack: () -> Unit) {
    val vm = LocalVM.current
    var b by remember { mutableStateOf(vm.lorebook(id) ?: Lorebook(id = id)) }
    fun upd(n: Lorebook) {
        b = n
        vm.update { d -> d.copy(lorebooks = if (d.lorebooks.any { it.id == n.id }) d.lorebooks.map { if (it.id == n.id) n else it } else d.lorebooks + n) }
    }
    fun updEntry(e: LoreEntry) = upd(b.copy(entries = b.entries.map { if (it.id == e.id) e else it }))

    Page("Лорбук", onBack, actions = {
        IconBtn(Icons.Filled.Delete, {
            vm.update { d -> d.copy(lorebooks = d.lorebooks.filter { it.id != b.id }, characters = d.characters.map { if (it.lorebookId == b.id) it.copy(lorebookId = "") else it }) }
            onBack()
        })
    }) {
        Field("Название", b.name, { upd(b.copy(name = it)) })
        GSlider("Глубина сканирования (сообщений)", b.scanDepth.toFloat(), 1f..30f, { upd(b.copy(scanDepth = it.toInt())) }, { it.toInt().toString() })
        GSlider("Бюджет (токенов)", b.tokenBudget.toFloat(), 100f..8000f, { upd(b.copy(tokenBudget = (it / 50).toInt() * 50)) }, { it.toInt().toString() })
        SectionTitle("ЗАПИСИ")
        b.entries.forEach { e ->
            Glass(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Field("Ключевые слова (через запятую)", e.keys, { updEntry(e.copy(keys = it)) })
                    Field("Содержимое", e.content, { updEntry(e.copy(content = it)) }, lines = 3)
                    GSwitch("Включено", e.enabled) { updEntry(e.copy(enabled = it)) }
                    GSwitch("Всегда в промпте", e.constant) { updEntry(e.copy(constant = it)) }
                    GButton("Удалить запись", { upd(b.copy(entries = b.entries.filter { it.id != e.id })) })
                }
            }
        }
        GButton("Добавить запись", { upd(b.copy(entries = b.entries + LoreEntry())) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Add)
    }
}
