package app.glasstavern

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

fun scaledBytes(b: ByteArray, max: Int, png: Boolean = true): ByteArray {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(b, 0, b.size, o)
    var s = 1
    while (o.outWidth / (s * 2) >= max && o.outHeight / (s * 2) >= max) s *= 2
    val bmp = BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = s }) ?: return b
    val k = max.toFloat() / maxOf(bmp.width, bmp.height)
    val out = if (k < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt().coerceAtLeast(1), (bmp.height * k).toInt().coerceAtLeast(1), true) else bmp
    val bos = ByteArrayOutputStream()
    if (png) out.compress(Bitmap.CompressFormat.PNG, 100, bos) else out.compress(Bitmap.CompressFormat.JPEG, 88, bos)
    return bos.toByteArray()
}

@Composable
fun Page(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack, actions)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).imePadding(),
        ) {
            content()
            Spacer(Modifier.height(32.dp).navigationBarsPadding())
        }
    }
}

@Composable
fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

// ------------------------------------------------------------------ персонаж

@Composable
fun CharacterEditor(id: String, onBack: () -> Unit) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    var c by remember { mutableStateOf(vm.character(id) ?: Character(id = id)) }
    fun upd(n: Character) { c = n; vm.saveCharacter(n) }
    var confirm by remember { mutableStateOf(false) }
    val pickAvatar = rememberAvatarPicker { out -> upd(c.copy(avatar = vm.store.saveImage(out, "png"))) }
    val export = rememberExporter("${c.name}.json") { Cards.exportJson(c, vm.lorebook(c.lorebookId)) }

    val exportG = rememberVaultGate(export)
    Page("Персонаж", onBack, actions = { IconBtn(Icons.Filled.Delete, { confirm = true }) }) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            Avatar(c.name, c.avatar, 84.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                GButton("Сменить аватар", pickAvatar, icon = Icons.Filled.Image)
                if (c.avatar.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    GButton("Убрать", { upd(c.copy(avatar = "")) })
                }
            }
        }
        Field("Имя", c.name, { upd(c.copy(name = it)) })
        Field("Описание", c.description, { upd(c.copy(description = it)) }, lines = 4)
        Field("Характер", c.personality, { upd(c.copy(personality = it)) }, lines = 3)
        Field("Предыстория", c.background, { upd(c.copy(background = it)) }, lines = 3)
        Field("Сценарий", c.scenario, { upd(c.copy(scenario = it)) }, lines = 3)
        Field("Инструкции для этого персонажа", c.instructions, { upd(c.copy(instructions = it)) }, lines = 3)
        Field("Первое сообщение", c.firstMes, { upd(c.copy(firstMes = it)) }, lines = 4)
        Field("Другие приветствия (разделяй строкой ---)", c.altGreetings.joinToString("\n---\n"),
            { t -> upd(c.copy(altGreetings = t.split("\n---\n").filter { it.isNotBlank() })) }, lines = 3)
        Field("Примеры диалога", c.mesExample, { upd(c.copy(mesExample = it)) }, lines = 4)
        Field("Системный промпт (перекрывает основной)", c.systemPrompt, { upd(c.copy(systemPrompt = it)) }, lines = 3)
        Field("Инструкция после истории", c.postHistory, { upd(c.copy(postHistory = it)) }, lines = 2)
        Field("Заметки автора", c.creatorNotes, { upd(c.copy(creatorNotes = it)) }, lines = 2)
        Field("Теги", c.tags, { upd(c.copy(tags = it)) })

        SectionTitle("ЗАМЕТКА АВТОРА ПЕРСОНАЖА")
        NoteEditor(c.note) { upd(c.copy(note = it)) }
        SectionTitle("ПАРАМЕТРЫ ГЕНЕРАЦИИ ПЕРСОНАЖА")
        GenOverridesEditor(c.gen) { upd(c.copy(gen = it)) }
        SectionTitle("Лорбук")
        ChipRow {
            Chip("Нет", c.lorebookId.isBlank()) { upd(c.copy(lorebookId = "")) }
            vm.data.lorebooks.forEach { Chip(raw(it.name), c.lorebookId == it.id) { upd(c.copy(lorebookId = it.id)) } }
        }
        SectionTitle("Пресет промпта для этого персонажа")
        ChipRow {
            Chip("Общий", c.presetId.isBlank()) { upd(c.copy(presetId = "")) }
            vm.data.presets.forEach { Chip(raw(it.name), c.presetId == it.id) { upd(c.copy(presetId = it.id)) } }
        }
        SectionTitle("Провайдер для этого персонажа")
        ChipRow {
            Chip("Общий", c.providerId.isBlank()) { upd(c.copy(providerId = "")) }
            vm.data.providers.forEach { Chip(raw(it.name), c.providerId == it.id) { upd(c.copy(providerId = it.id)) } }
        }
        ProtectSwitch("character", c.id, "Шифровать все чаты этого персонажа")
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GButton("Экспорт (V2 JSON)", exportG, Modifier.weight(1f), icon = Icons.Filled.Share)
            GButton("Новый чат", {
                if (vm.canCreateChat(c.id)) { vm.newChat(c.id); onBack() }
                else Toast.makeText(ctx, tr("Сначала разблокируй шифрование"), Toast.LENGTH_SHORT).show()
            }, Modifier.weight(1f), primary = true, icon = Icons.Filled.Add)
        }
        Spacer(Modifier.height(8.dp))
        GButton("Дублировать", { vm.duplicateCharacter(c.id); onBack() }, Modifier.fillMaxWidth(), icon = Icons.Filled.ContentCopy)
    }
    if (confirm) ConfirmDialog("Удалить персонажа?", "Вместе с его чатами. Заметки, привязанные только к нему, сохранятся и ждут решения в плагине «Заметки».", { vm.deleteCharacter(c.id); onBack() }, { confirm = false })
}

// ------------------------------------------------------------------ персона

@Composable
fun PersonaEditor(id: String, onBack: () -> Unit) {
    val vm = LocalVM.current
    val nav = LocalNav.current
    val cur = vm.data.personas.firstOrNull { it.id == id }
    // после разблокировки хранилища карточка перечитывается: вместо заглушки появляются настоящие поля
    var p by remember(id, cur?.locked) { mutableStateOf(cur ?: Persona(id = id)) }
    fun upd(n: Persona) { p = n; vm.savePersona(n) }
    val pick = rememberAvatarPicker { out -> upd(p.copy(avatar = vm.store.saveImage(out, "png"))) }
    val active = vm.persona.id == p.id
    val closed = vm.personaLocked(p)

    Page("Персона", onBack, actions = {
        if (!closed && vm.data.personas.size > 1) IconBtn(Icons.Filled.Delete, { vm.deletePersona(p.id); onBack() })
    }) {
        if (closed) {
            // зашифрованная персона не открывается и не редактируется, пока не введён пароль
            Glass(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Lock, null, Modifier.size(48.dp), tint = Color(LocalLook.current.accent))
                    Spacer(Modifier.height(10.dp))
                    Text("Персона зашифрована", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, fontSize = 18.sp)
                    Text("Описание, характер, предыстория и инструкции скрыты. Введи пароль, чтобы открыть и изменить карточку.", fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp), color = LocalContentColor.current.copy(alpha = 0.7f))
                    GButton("Разблокировать", { nav.push(ScUnlock) }, Modifier.fillMaxWidth().padding(top = 14.dp), primary = true, icon = Icons.Filled.LockOpen)
                }
            }
            return@Page
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
            Avatar(p.name, p.avatar, 84.dp)
            Spacer(Modifier.width(14.dp))
            GButton("Сменить аватар", pick, icon = Icons.Filled.Image)
        }
        Field("Имя", p.name, { upd(p.copy(name = it)) })
        Field("Описание (кто ты в этой истории)", p.description, { upd(p.copy(description = it)) }, lines = 5)
        Field("Характер", p.personality, { upd(p.copy(personality = it)) }, lines = 3)
        Field("Предыстория", p.background, { upd(p.copy(background = it)) }, lines = 3)
        Field("Дополнительные инструкции", p.instructions, { upd(p.copy(instructions = it)) }, lines = 3)
        ProtectSwitch("persona", p.id, "Шифровать эту персону и все её чаты")
        Spacer(Modifier.height(10.dp))
        GButton(if (active) "Эта персона активна" else "Сделать активной", { vm.update { it.copy(activePersona = p.id) } }, Modifier.fillMaxWidth(), primary = !active)
        GButton("Дублировать", { vm.duplicatePersona(p.id); onBack() }, Modifier.fillMaxWidth().padding(top = 8.dp), icon = Icons.Filled.ContentCopy)
        Text("Имя подставляется вместо {{user}}. Новые чаты используют активную персону.", fontSize = 12.sp,
            modifier = Modifier.padding(top = 8.dp), color = LocalContentColor.current.copy(alpha = 0.6f))
    }
}

// ------------------------------------------------------------------ провайдер

private val QUICK = listOf(
    "OpenAI" to "https://api.openai.com/v1",
    "OpenRouter" to "https://openrouter.ai/api/v1",
    "Groq" to "https://api.groq.com/openai/v1",
    "DeepSeek" to "https://api.deepseek.com/v1",
    "Mistral" to "https://api.mistral.ai/v1",
    "Together" to "https://api.together.xyz/v1",
    "xAI" to "https://api.x.ai/v1",
    "Gemini" to "https://generativelanguage.googleapis.com/v1beta/openai",
    "Anthropic" to "https://api.anthropic.com/v1",
    "Ollama" to "http://localhost:11434/v1",
    "LM Studio" to "http://localhost:1234/v1",
    "OpenClaw" to "http://127.0.0.1:18789/v1",
)

@Composable
fun ProviderEditor(id: String, onBack: () -> Unit) {
    val vm = LocalVM.current
    val nav = LocalNav.current
    var p by remember { mutableStateOf(vm.data.providers.firstOrNull { it.id == id } ?: Provider(id = id)) }
    fun upd(n: Provider) {
        p = n
        vm.update { d -> d.copy(providers = if (d.providers.any { it.id == n.id }) d.providers.map { if (it.id == n.id) n else it } else d.providers + n) }
    }
    val scope = rememberCoroutineScope()
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var info by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    val active = vm.provider.id == p.id

    Page("Провайдер", onBack, actions = {
        if (vm.data.providers.size > 1) IconBtn(Icons.Filled.Delete, { vm.update { d -> d.copy(providers = d.providers.filter { it.id != p.id }) }; onBack() })
    }) {
        SectionTitle("Быстрая настройка (любой OpenAI-совместимый API)")
        ChipRow {
            QUICK.forEach { (n, u) ->
                Chip(n, p.baseUrl == u) {
                    val k = when (n) { "OpenRouter" -> "openrouter"; "Anthropic" -> "anthropic"; "OpenClaw" -> "openclaw"; else -> "openai" }
                    upd(p.copy(baseUrl = u, kind = k, model = if (k == "openclaw") "openclaw" else p.model,
                        name = if (p.name == tr("Новый провайдер")) n else p.name))
                }
            }
        }
        SectionTitle("ТИП ПРОВАЙДЕРА")
        ChipRow { Providers.KINDS.forEach { k -> Chip(Providers.kindLabel(k), p.kind == k) { upd(p.copy(kind = k)) } } }
        Text("Тип определяет, какие параметры отправляются. OpenClaw: включи chat completions в gateway, модель openclaw или openclaw/<agentId>.", fontSize = 12.sp,
            color = LocalContentColor.current.copy(alpha = 0.6f))
        Field("Название", p.name, { upd(p.copy(name = it)) })
        Field("Base URL", p.baseUrl, { upd(p.copy(baseUrl = it)) })
        val keysClosed = Vault.keysLocked(p)
        if (keysClosed) {
            // ключ зашифрован паролем и в памяти закрыт: править его нельзя, пока пароль не введён
            Glass(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Lock, null, tint = Color(LocalLook.current.accent))
                    Text("API ключ зашифрован паролем", Modifier.weight(1f).padding(horizontal = 10.dp), fontSize = 13.sp)
                    GButton("Открыть", { nav.push(ScUnlock) })
                }
            }
        } else Field("API ключ", p.apiKey, { upd(p.copy(apiKey = it)) }, password = true)
        Field("Модель", p.model, { upd(p.copy(model = it)) })
        Field("Путь чата", p.chatPath, { upd(p.copy(chatPath = it)) })
        GSwitch("Модель понимает картинки (vision)", p.vision) { upd(p.copy(vision = it)) }
        if (!keysClosed) Field("Доп. заголовки (Имя: значение, по строке)", p.extraHeaders, { upd(p.copy(extraHeaders = it)) }, lines = 2)
        SectionTitle("ПАРАМЕТРЫ И СОВМЕСТИМОСТЬ")
        GenOverridesEditor(p.gen) { upd(p.copy(gen = it)) }
        ChipRow { listOf("auto", "max_tokens", "max_completion_tokens").forEach { k -> Chip(k, p.tokensParam == k) { upd(p.copy(tokensParam = k)) } } }
        GSwitch("Отправлять top_p (если ≠ 1)", p.sendTopP) { upd(p.copy(sendTopP = it)) }
        GSwitch("Отправлять штрафы (frequency/presence)", p.sendPenalties) { upd(p.copy(sendPenalties = it)) }
        Field("Свои параметры запроса (JSON, null удаляет ключ)", p.extraBody, { upd(p.copy(extraBody = it)) }, lines = 3)
        if (Net.parseExtra(p.extraBody).isFailure) Text("Некорректный JSON: параметры не применяются.", fontSize = 12.sp, color = Color(0xFFFF6B6B))

        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GButton(if (loading) "Загрузка…" else "Список моделей", {
                loading = true; info = null
                scope.launch {
                    try { models = Net.models(p); info = tr("Моделей: ${models.size}") }
                    catch (e: Throwable) { info = e.message ?: e.toString() }
                    loading = false
                }
            }, Modifier.weight(1f), icon = Icons.Filled.Refresh)
            GButton(if (active) "Активен" else "Сделать активным", { vm.update { it.copy(activeProvider = p.id) } }, Modifier.weight(1f), primary = !active)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GButton(if (testing) "Проверка…" else "Проверить соединение", {
                testing = true; info = null
                scope.launch { val r = Net.test(p); info = r.second; testing = false }
            }, Modifier.weight(1f), icon = Icons.Filled.CheckCircle)
            GButton("Дублировать", { vm.duplicateProvider(p.id); onBack() }, Modifier.weight(1f), icon = Icons.Filled.ContentCopy)
        }
        info?.let { Text(raw(it), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp), color = LocalContentColor.current.copy(alpha = 0.7f)) }
        if (models.isNotEmpty()) {
            SectionTitle("Выбери модель")
            Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                models.forEach { m ->
                    Text(raw(m), Modifier.fillMaxWidth().glass(alpha = if (m == p.model) 0.35f else 0.08f)
                        .clickableNoRipple { upd(p.copy(model = m)) }.padding(12.dp), fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = this.then(Modifier.clickable(onClick = onClick))
