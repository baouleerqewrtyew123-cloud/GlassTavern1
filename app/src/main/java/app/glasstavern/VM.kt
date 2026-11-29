package app.glasstavern

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Единственный экземпляр на процесс (см. App). Генерация идёт в собственном scope и не зависит от Activity. */
class VM(private val app: Application) {
    val store = Store(app)
    var data by mutableStateOf(AppData())
        private set

    init {
        // язык нужен до миграции: названия-заготовки переводятся один раз на текущий язык
        PluginHealth.attach(java.io.File(app.filesDir, "plugin-errors.json"))
        val loaded = store.load()
        Lang.apply(loaded.look.lang)
        data = Migrate.run(loaded)
        if (data !== loaded) store.save(data)
        pruneDeadCharacterRefs()
    }

    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // состояние генерации вынесено отдельно, чтобы токены не перерисовывали весь список
    var genTarget by mutableStateOf<String?>(null); private set
    var genChat by mutableStateOf<String?>(null); private set
    var streamText by mutableStateOf(""); private set
    var error by mutableStateOf<String?>(null)
    private var job: Job? = null

    val generating get() = genTarget != null

    fun update(f: (AppData) -> AppData) {
        data = f(data)
        Lang.apply(data.look.lang)
        store.save(data, vaultKey)
    }

    // ---------- выборки ----------
    val provider get() = data.providers.firstOrNull { it.id == data.activeProvider } ?: data.providers.firstOrNull() ?: Provider()
    val persona get() = data.personas.firstOrNull { it.id == data.activePersona } ?: data.personas.firstOrNull() ?: Persona()
    val preset get() = data.presets.firstOrNull { it.id == data.activePreset } ?: data.presets.firstOrNull() ?: Preset()
    fun character(id: String) = data.characters.firstOrNull { it.id == id }
    fun chat(id: String) = data.chats.firstOrNull { it.id == id }
    fun lorebook(id: String) = data.lorebooks.firstOrNull { it.id == id }

    // ---------- персонажи ----------
    fun saveCharacter(c: Character) = update { d ->
        d.copy(characters = if (d.characters.any { it.id == c.id }) d.characters.map { if (it.id == c.id) c else it } else d.characters + c)
    }

    fun duplicateCharacter(id: String): String {
        val c = character(id) ?: return ""
        val n = c.copy(id = uid(), name = c.name + " " + tr("(копия)"))
        update { it.copy(characters = it.characters + n) }
        return n.id
    }

    fun duplicatePersona(id: String): String {
        val p = data.personas.firstOrNull { it.id == id } ?: return ""
        if (personaLocked(p)) return ""
        val n = p.copy(id = uid(), name = p.name + " " + tr("(копия)"))
        update { it.copy(personas = it.personas + n) }
        return n.id
    }

    /** Сохранение карточки персоны. Заблокированную (зашифрованную) персону изменить нельзя. */
    fun savePersona(n: Persona) = update { d ->
        val old = d.personas.firstOrNull { it.id == n.id }
        if (old != null && (old.locked || (Vault.isProtected(d, old) && !vaultUnlocked))) d
        else d.copy(personas = if (old != null) d.personas.map { if (it.id == n.id) n else it } else d.personas + n)
    }

    /** Персона закрыта: в памяти заглушка, либо она защищена, но хранилище ещё не разблокировано (старая запись без шифрования). */
    fun personaLocked(p: Persona) = p.locked || (data.vault.enabled && p.id in data.vault.personas && !vaultUnlocked)

    /** Удаление персоны: чаты, где она выбрана, переходят на активную (история не теряется). */
    fun deletePersona(id: String) = update { d ->
        val victim = d.personas.firstOrNull { it.id == id }
        if (d.personas.size <= 1 || (victim != null && (victim.locked || (Vault.isProtected(d, victim) && !vaultUnlocked)))) d else {
            val rest = d.personas.filter { it.id != id }
            val fallback = rest.firstOrNull { it.id == d.activePersona }?.id ?: rest.first().id
            d.copy(
                personas = rest, activePersona = if (d.activePersona == id) fallback else d.activePersona,
                chats = d.chats.map { if (it.personaId == id) it.copy(personaId = fallback) else it },
                vault = d.vault.copy(personas = d.vault.personas - id),
            )
        }
    }

    fun duplicateProvider(id: String): String {
        val p = data.providers.firstOrNull { it.id == id } ?: return ""
        // закрытые паролем ключи привязаны к id провайдера: копия получает пустые, их вводят заново
        val n = p.copy(id = uid(), name = p.name + " " + tr("(копия)")).let { if (Vault.keysLocked(it)) it.copy(apiKey = "", extraHeaders = "") else it }
        update { it.copy(providers = it.providers + n) }
        return n.id
    }

    fun duplicatePreset(id: String): String {
        val p = data.presets.firstOrNull { it.id == id } ?: return ""
        val n = p.copy(id = uid(), name = p.name + " " + tr("(копия)"), blocks = p.blocks.map { it.copy(id = uid()) })
        update { it.copy(presets = it.presets + n) }
        return n.id
    }

    /** Настройки разговора (персона, провайдер, модель, параметры, заметка): не меняют «время обновления» чата. */
    fun chatSettings(id: String, f: (Chat) -> Chat) = update { d -> d.copy(chats = d.chats.map { if (it.id == id && !it.locked) f(it) else it }) }

    /**
     * Удаляет персонажа и его чаты. Заметки плагина не удаляются никогда: ссылка на персонажа убирается, если у заметки есть другие
     * персонажи; заметки только этого персонажа остаются и ждут решения пользователя (плагин «Заметки» → «Заметки удалённых персонажей»).
     */
    fun deleteCharacter(id: String) {
        data.chats.filter { it.characterId == id }.forEach { PluginPending.clearChat(it.id) }
        update { d ->
            d.copy(
                characters = d.characters.filter { it.id != id }, chats = d.chats.filter { it.characterId != id },
                vault = d.vault.copy(characters = d.vault.characters - id),
            )
        }
        pruneDeadCharacterRefs()
    }

    fun importCard(bytes: ByteArray): String? {
        if (dataLocked) return null
        val imp = Cards.parse(bytes) ?: return null
        var c = imp.character
        if (imp.png != null) c = c.copy(avatar = store.saveImage(scaledBytes(imp.png, 768), "png"))
        update { d ->
            d.copy(
                characters = d.characters + c,
                lorebooks = if (imp.lorebook != null) d.lorebooks + imp.lorebook else d.lorebooks,
            )
        }
        return c.name
    }

    // ---------- чаты ----------
    private fun chatUpdate(id: String, f: (Chat) -> Chat) = update { d ->
        d.copy(chats = d.chats.map { if (it.id == id && !it.locked) f(it).copy(updated = System.currentTimeMillis()) else it })
    }

    fun newChat(characterId: String): String {
        // чат защищённого персонажа/персоны нельзя создать, пока хранилище заблокировано: он лёг бы на диск открытым
        if (!canCreateChat(characterId)) return ""
        val ch = character(characterId) ?: return ""
        val p = persona
        val greet = Prompt.macros(ch.firstMes, ch, p)
        val greetings = listOf(greet) + ch.altGreetings.map { Prompt.macros(it, ch, p) }
        val msgs = if (greet.isBlank()) emptyList() else listOf(Message(role = "assistant", swipes = greetings))
        val chat = Numbering.normalize(Chat(characterId = characterId, personaId = p.id, title = ch.name, messages = msgs, created = System.currentTimeMillis()))
        update { it.copy(chats = it.chats + chat) }
        return chat.id
    }

    /** Импорт чата SillyTavern к персонажу ([STChat.parse]). Возвращает id нового чата или "", если данные заперты паролем или персонажа нет. */
    fun importChat(p: STChat.Parsed, characterId: String): String {
        if (dataLocked || !canCreateChat(characterId)) return ""
        val ch = character(characterId) ?: return ""
        val chat = Numbering.normalize(Chat(
            characterId = characterId, personaId = persona.id, title = ch.name, messages = p.messages,
            created = p.created, updated = p.messages.maxOf { it.time },
        ))
        update { it.copy(chats = it.chats + chat) }
        return chat.id
    }

    fun renameChat(id: String, title: String) = update { d ->
        d.copy(chats = d.chats.map { if (it.id == id && !it.locked) it.copy(title = title.ifBlank { it.title }) else it })
    }

    /** Удаляет чат; его ветки переезжают к родителю удалённого. */
    fun deleteChat(id: String) = update { d ->
        PluginPending.clearChat(id)
        val parent = d.chats.firstOrNull { it.id == id }?.parentId.orEmpty()
        d.copy(
            chats = d.chats.filter { it.id != id }.map { if (it.parentId == id) it.copy(parentId = parent) else it },
            vault = d.vault.copy(chats = d.vault.chats - id),
        )
    }

    /** Новая ветка: копия чата до выбранного сообщения включительно. */
    fun branch(chatId: String, msgId: String): String {
        val c = chat(chatId) ?: return ""
        val idx = c.messages.indexOfFirst { it.id == msgId }
        if (idx < 0) return ""
        val n = data.chats.count { it.characterId == c.characterId && it.parentId.isNotBlank() } + 1
        val b = Chat(
            characterId = c.characterId, personaId = c.personaId, title = tr("Ветка $n"),
            messages = c.messages.take(idx + 1), parentId = c.id, branchFrom = idx + 1, created = System.currentTimeMillis(),
            nextNum = (c.messages.take(idx + 1).maxOfOrNull { it.num } ?: 0) + 1,
        )
        update { it.copy(chats = it.chats + b, vault = if (c.id in it.vault.chats) it.vault.copy(chats = it.vault.chats + b.id) else it.vault) }
        return b.id
    }

    fun editMessage(chatId: String, msgId: String, text: String, asNewSwipe: Boolean = false) = chatUpdate(chatId) { c ->
        c.copy(messages = c.messages.map { m ->
            if (m.id != msgId) m
            else if (asNewSwipe) m.copy(swipes = m.swipes + text, swipe = m.swipes.size)
            else m.copy(swipes = m.swipes.mapIndexed { i, s -> if (i == m.swipe) text else s })
        })
    }

    fun deleteMessages(chatId: String, ids: Set<String>) =
        chatUpdate(chatId) { c -> c.copy(messages = c.messages.filter { it.id !in ids }) }

    /** Удалить это сообщение и всё после него. */
    fun deleteFrom(chatId: String, msgId: String) = chatUpdate(chatId) { c ->
        val i = c.messages.indexOfFirst { it.id == msgId }
        if (i < 0) c else c.copy(messages = c.messages.take(i))
    }

    /** Удалить это сообщение и всё до него. */
    fun deleteUpTo(chatId: String, msgId: String) = chatUpdate(chatId) { c ->
        val i = c.messages.indexOfFirst { it.id == msgId }
        if (i < 0) c else c.copy(messages = c.messages.drop(i + 1))
    }

    fun swipe(chatId: String, msgId: String, delta: Int) {
        val c = chat(chatId) ?: return
        val m = c.messages.firstOrNull { it.id == msgId } ?: return
        val next = m.swipe + delta
        if (next < 0) return
        if (next >= m.swipes.size) {
            // свайп вправо за край = новая генерация (только для последнего сообщения)
            if (m.role == "assistant" && c.messages.last().id == m.id && !generating) generate(chatId, m.id)
            return
        }
        chatUpdate(chatId) { ch -> ch.copy(messages = ch.messages.map { if (it.id == msgId) it.copy(swipe = next) else it }) }
    }

    // ---------- вложения ----------
    fun imageAttachment(bytes: ByteArray, name: String): Attachment? {
        val jpg = runCatching { scaledBytes(bytes, 1280, png = false) }.getOrNull() ?: return null
        return Attachment(kind = "image", name = name, file = store.saveImage(jpg, "jpg"))
    }

    /** Текстовый файл целиком вставляется в сообщение. Бинарные форматы (PDF, docx...) не поддерживаются. */
    fun fileAttachment(bytes: ByteArray, name: String): Attachment? {
        val head = bytes.take(4000)
        if (head.isEmpty() || head.count { it.toInt() == 0 } > 0) return null
        val text = String(bytes, Charsets.UTF_8).take(100_000)
        return Attachment(kind = "file", name = name, text = text)
    }

    // ---------- генерация ----------
    /**
     * false = ничего не отправлено. Пустое сообщение при выбранных заметках / результате монетки / сделке не отправляется
     * и ничего не расходует: выбор остаётся, пока пользователь сам не решит (напишет текст или уберёт выбор).
     * Пустая отправка без выбора, как и раньше, просит персонажа продолжить.
     */
    fun send(chatId: String, text: String, attachments: List<Attachment> = emptyList()): Boolean {
        if (generating) return false
        val hasContent = text.isNotBlank() || attachments.isNotEmpty()
        if (!hasContent && PluginPending.any(chatId)) return false
        if (hasContent) {
            // выбор плагинов (заметки, монетка, сделка) забирается ровно один раз и привязывается к этому сообщению
            val inj = PluginHooks.consume(this, chatId)
            chatUpdate(chatId) { Numbering.append(it, Message(role = "user", swipes = listOf(text.trim()), attachments = attachments, inject = inj)) }
        }
        generate(chatId, null)
        return true
    }

    fun regenerate(chatId: String) {
        val c = chat(chatId) ?: return
        val last = c.messages.lastOrNull() ?: return
        if (generating) return
        if (last.role == "assistant") generate(chatId, last.id) else generate(chatId, null)
    }

    fun stop() { job?.cancel() }

    private fun startService() {
        runCatching { ContextCompat.startForegroundService(app, Intent(app, GenService::class.java)) }
    }

    private fun stopService() {
        runCatching { app.stopService(Intent(app, GenService::class.java)) }
    }

    /** Провайдер для чата: чат → персонаж → общий; модель чата перекрывает модель провайдера. */
    fun providerFor(c: Chat, ch: Character): Provider {
        val base = data.providers.firstOrNull { it.id == c.providerId }
            ?: data.providers.firstOrNull { it.id == ch.providerId } ?: provider
        return if (c.model.isNotBlank()) base.copy(model = c.model) else base
    }

    fun presetFor(ch: Character) = data.presets.firstOrNull { it.id == ch.presetId } ?: preset

    fun personaFor(c: Chat) = data.personas.firstOrNull { it.id == c.personaId } ?: persona

    /** Единая точка сборки запроса: используется генерацией, имперсонацией, предпросмотром и отчётом о контексте. */
    fun assemble(chatId: String, impersonate: Boolean = false, upTo: Int? = null): Assembly? {
        val c = chat(chatId) ?: return null
        val ch = character(c.characterId) ?: return null
        val look = data.look
        return Prompt.assemble(
            c, ch, personaFor(c), presetFor(ch), lorebook(ch.lorebookId),
            Gen.resolve(presetFor(ch), providerFor(c, ch), ch, c), data.note,
            upTo ?: c.messages.size, look.showEmotions && look.emotionMode == 1 && !impersonate,
            if (impersonate) data.imp.prompt.ifBlank { DEFAULT_IMPERSONATION } else null,
            injects = if (impersonate) emptyList() else PluginHooks.injects(this, c, upTo ?: c.messages.size) + StoryPlugin.ctxInject(this, c, upTo ?: c.messages.size),
        )
    }

    private fun generate(chatId: String, existing: String?) {
        val c = chat(chatId) ?: return
        val ch = character(c.characterId) ?: return
        val prov = providerFor(c, ch)
        if (Vault.keysLocked(prov)) { error = tr("Ключ API зашифрован: введи пароль в настройках шифрования"); return }
        val eff = Gen.resolve(presetFor(ch), prov, ch, c)
        val look = data.look
        val tagMode = look.showEmotions && look.emotionMode == 1
        val upTo = if (existing == null) c.messages.size else c.messages.indexOfFirst { it.id == existing }
        val msgs = (assemble(chatId, false, upTo) ?: return).msgs

        val target: String
        if (existing == null) {
            val m = Message(role = "assistant", swipes = listOf(""))
            target = m.id
            chatUpdate(chatId) { Numbering.append(it, m) }
        } else {
            target = existing
            chatUpdate(chatId) { cc ->
                cc.copy(messages = cc.messages.map { if (it.id == existing) it.copy(swipes = it.swipes + "", swipe = it.swipes.size) else it })
            }
        }

        error = null
        streamText = ""
        genTarget = target
        genChat = chatId
        startService()
        job = scope.launch {
            val sb = StringBuilder()
            var last = 0L
            var attempt = 0
            while (true) {
                try {
                    Net.chat(prov, eff, msgs) { name -> imageDataUrl(name) }.collect {
                        sb.append(it)
                        val now = System.currentTimeMillis()
                        if (now - last > 45) { streamText = sb.toString(); last = now }
                    }
                    break
                } catch (e: CancellationException) {
                    break   // остановлено пользователем — оставляем что успело прийти
                } catch (e: Throwable) {
                    // автоповтор только для временных сбоев и только пока ничего не пришло
                    if (sb.isEmpty() && attempt < 2 && Net.transient(e)) {
                        attempt++
                        try { delay(1200L * attempt) } catch (c2: CancellationException) { break }
                        continue
                    }
                    error = e.message ?: e.toString()
                    break
                }
            }
            val raw = sb.toString().trim()
            val (clean, tagged) = if (tagMode) Emotions.extract(raw) else raw to ""
            val emo = tagged.ifBlank { Emotions.detect(clean) }
            commit(chatId, target, clean, emo)
            genTarget = null
            genChat = null
            streamText = ""
            stopService()
            val gone = chat(chatId) == null   // чат стёрт по секретному коду: никаких сводок и уведомлений с его текстом
            if (clean.isNotBlank() && error == null && !gone) StoryPlugin.maybeAuto(this@VM, chatId)
            // текст ответа защищённого чата не должен попадать в шторку уведомлений
            val prot = chat(chatId)?.let { Vault.isProtected(data, it) } == true
            if (!(app as App).foreground && !gone) {
                if (clean.isNotBlank()) Notif.done(app, if (prot) "GlassTavern" else ch.name, if (prot) tr("Ответ готов") else clean)
                else error?.let { Notif.done(app, tr("Ошибка генерации"), it) }
            }
            if (lockPending) vaultLock()
        }
    }

    /** Повтор после ошибки: неудачная пустая реплика уже убрана, поэтому это обычная регенерация. */
    fun retry(chatId: String) { error = null; regenerate(chatId) }

    // ---------- имперсонация: черновик реплики от лица персоны, никогда не отправляется сам ----------
    var impText by mutableStateOf(""); private set
    var impBusy by mutableStateOf(false); private set
    var impError by mutableStateOf<String?>(null)
    val impAlts = mutableStateListOf<String>()
    private var impJob: Job? = null

    fun impEdit(t: String) { impText = t }
    fun impReset() { impStop(); impText = ""; impError = null; impAlts.clear() }
    fun impStop() { impJob?.cancel() }

    fun impersonate(chatId: String) {
        if (impBusy || generating || !data.imp.enabled) return
        val c = chat(chatId) ?: return
        val ch = character(c.characterId) ?: return
        val prov = providerFor(c, ch)
        if (Vault.keysLocked(prov)) { impError = tr("Ключ API зашифрован: введи пароль в настройках шифрования"); return }
        val eff = Gen.resolve(presetFor(ch), prov, ch, c)
        val msgs = (assemble(chatId, true) ?: return).msgs
        // прошлый вариант сохраняем как альтернативу
        if (impText.isNotBlank() && impText !in impAlts) { impAlts.add(0, impText); while (impAlts.size > 8) impAlts.removeAt(impAlts.lastIndex) }
        impText = ""; impError = null; impBusy = true
        impJob = scope.launch {
            val sb = StringBuilder()
            var attempt = 0
            while (true) {
                try {
                    Net.chat(prov, eff, msgs) { name -> imageDataUrl(name) }.collect { sb.append(it); impText = sb.toString() }
                    break
                } catch (e: CancellationException) { break }
                catch (e: Throwable) {
                    if (sb.isEmpty() && attempt < 2 && Net.transient(e)) {
                        attempt++
                        try { delay(1200L * attempt) } catch (c2: CancellationException) { break }
                        continue
                    }
                    impError = e.message ?: e.toString(); break
                }
            }
            val u = personaFor(c).name
            impText = sb.toString().trim().removePrefix("$u:").removePrefix("{{user}}:").trim()
            impBusy = false
        }
    }

    private fun imageDataUrl(name: String): String? {
        val f = store.imageFile(name) ?: return null
        val b64 = android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
        return "data:image/jpeg;base64,$b64"
    }

    private fun commit(chatId: String, msgId: String, text: String, emotion: String) = chatUpdate(chatId) { c0 ->
        // неудавшаяся генерация убирает пустую реплику; если она была последней выданной, её номер освобождается (она никогда не была видна)
        val removed = c0.messages.firstOrNull { it.id == msgId && text.isEmpty() && it.swipes.size <= 1 }
        val c = if (removed != null && removed.num > 0 && removed.num == c0.nextNum - 1) c0.copy(nextNum = removed.num) else c0
        c.copy(messages = c.messages.mapNotNull { m ->
            if (m.id != msgId) return@mapNotNull m
            if (text.isNotEmpty()) {
                val em = m.emotions.toMutableList()
                while (em.size < m.swipes.size) em.add("")
                em[m.swipe] = emotion
                m.copy(swipes = m.swipes.mapIndexed { i, s -> if (i == m.swipe) text else s }, emotions = em)
            } else if (m.swipes.size <= 1) null
            else {
                val sw = m.swipes.filterIndexed { i, _ -> i != m.swipe }
                val em = m.emotions.filterIndexed { i, _ -> i != m.swipe }
                m.copy(swipes = sw, emotions = em, swipe = (m.swipe - 1).coerceIn(0, sw.lastIndex))
            }
        })
    }

    // ---------- секретный код стирания и сбросы (логика в Reset.kt, экран в Settings.kt) ----------
    /** Совпадает ли [text] с секретным кодом (PBKDF2: не вызывать на главном потоке). Нужен и для запрета пароля, равного коду. */
    fun panicClash(text: String): Boolean = Panic.matches(text, data.panic)

    /** Дёшево и без хэша: имеет ли смысл проверять [text] как код (задан ли он и совпадает ли длина). */
    fun panicMayMatch(text: String): Boolean = data.panic.enabled && text.length == data.panic.len

    /** Стирает все чаты, персоны и персонажей (и их файлы). Тихо: никаких сообщений и следов в уведомлениях. */
    fun panicWipe() {
        job?.cancel(); impReset()
        PluginPending.notes.clear(); PluginPending.coin.clear(); PluginPending.devil.clear()
        error = null
        val keep = Panic.keepFiles(data)
        data = Panic.wipe(data, tr("Я"))
        Vault.clearCache()
        store.wipeNow(data, vaultKey, keep)
    }

    /** Проверка текста из поля ввода чата: [done](true) = это был код, данные стёрты. Хэш считается в фоне. */
    fun panicCheck(text: String, done: (Boolean) -> Unit) {
        if (!panicMayMatch(text)) { done(false); return }
        val pcfg = data.panic
        scope.launch {
            val hit = withContext(Dispatchers.Default) { Panic.matches(text, pcfg) }
            if (hit) panicWipe()
            done(hit)
        }
    }

    /** Задать или сменить код. null = готово, иначе текст ошибки (русский ключ локализации). */
    fun panicSet(code: String, done: (String?) -> Unit) {
        Panic.validate(code)?.let { done(it); return }
        val vcfg = data.vault
        scope.launch {
            val err = withContext(Dispatchers.Default) {
                if (vcfg.enabled && Vault.keyFor(code, vcfg) != null) "Код совпадает с паролем шифрования" else null
            }
            if (err != null) { done(err); return@launch }
            val cfg = withContext(Dispatchers.Default) { Panic.create(code) }
            update { it.copy(panic = cfg) }
            done(null)
        }
    }

    fun panicClear() = update { it.copy(panic = PanicCfg()) }

    /** Персональные настройки чатов и персонажей → к общим. */
    fun resetPersonal() = update { Reset.personal(it) }

    /** Глобальные настройки → заводские (кроме ключей, данных и шифрования, см. [Reset.global]). Ненужные обои удаляются с диска. */
    fun resetGlobal() {
        val old = data.look
        update { Reset.global(it) }
        store.deleteImages(setOf(old.wallpaper, old.sheetBg) - Panic.keepFiles(data))
    }

    // ---------- темы, шрифты, цвета (логика в Themes.kt, Fonts.kt, ColorPicker.kt) ----------
    fun applyTheme(t: BuiltinTheme) = update { d -> d.copy(look = t.apply(d.look).copy(arch = false)) }

    fun applyUserTheme(id: String) = update { d ->
        val u = d.userThemes.firstOrNull { it.id == id }
        if (u == null) d else d.copy(look = Themes.merge(d.look, u.look) { Fonts.exists(it) })
    }

    fun saveCurrentTheme(name: String) = update { d -> d.copy(userThemes = d.userThemes + UserTheme(name = Themes.cleanName(name), look = Themes.portable(d.look, local = true))) }
    fun renameTheme(id: String, name: String) = update { d -> d.copy(userThemes = d.userThemes.map { if (it.id == id) it.copy(name = Themes.cleanName(name)) else it }) }
    fun deleteTheme(id: String) = update { d -> d.copy(userThemes = d.userThemes.filter { it.id != id }) }

    /** ids = null: текущий вид одной темой. Пока шифрование заперто, экспорт пустой (как и остальной). */
    fun exportThemes(ids: List<String>?): String {
        if (dataLocked) return ""
        val list = if (ids == null) listOf(tr("Моя тема") to data.look) else data.userThemes.filter { it.id in ids }.map { it.name to it.look }
        return Themes.exportJson(list)
    }

    /** Число добавленных тем или -1, если файл не подошёл. */
    fun importThemes(text: String): Int {
        if (dataLocked) return -1
        val t = Themes.parse(text) ?: return -1
        update { it.copy(userThemes = it.userThemes + t) }
        return t.size
    }

    fun unlockArch() = update { it.copy(archUnlocked = true) }
    fun setArch(on: Boolean) = update { it.copy(look = it.look.copy(arch = on)) }

    /** Импорт шрифта ttf/otf: сразу применяется. false = это не шрифт или файл повреждён. */
    fun addFont(bytes: ByteArray, fileName: String): Boolean {
        val f = Fonts.install(bytes, fileName) ?: return false
        update { d -> d.copy(fonts = d.fonts + f, look = d.look.copy(fontFamily = 3, fontId = f.id)) }
        return true
    }

    fun deleteFont(id: String) {
        Fonts.remove(id)
        update { d -> d.copy(fonts = d.fonts.filter { it.id != id }, look = if (d.look.fontId == id) d.look.copy(fontFamily = 0, fontId = "") else d.look) }
    }

    fun pushRecentColor(c: Long) = update { d -> d.copy(recentColors = (listOf(c) + d.recentColors.filter { it != c }).take(12)) }

    // ---------- импорт / экспорт ----------
    /** Пока включено шифрование и пароль не введён, любой импорт и экспорт данных запрещён. */
    val dataLocked get() = data.vault.enabled && !vaultUnlocked

    fun exportAll(): String = if (dataLocked) "" else store.exportJson(data, vaultKey)
    fun importAll(text: String): Boolean = if (dataLocked) false else runCatching {
        val d = Migrate.run(store.importJson(text))
        // у импортированных данных может быть другой пароль: старый ключ к ним не подходит, хранилище блокируется
        vaultKey = null; vaultUnlocked = false; lockPending = false; Vault.clearCache(); impReset()
        update { d }
    }.isSuccess

    // ---------- шифрование чатов (логика в Vault.kt, экраны в VaultUI.kt) ----------
    /** Ключ хранится только в памяти процесса. Массив не обнуляется: его может держать фоновая запись на диск. */
    @Volatile private var vaultKey: ByteArray? = null
    var vaultUnlocked by mutableStateOf(false); private set
    var vaultBusy by mutableStateOf(false); private set
    internal var lockPending = false
    private var leftAt = 0L

    val vaultOn get() = data.vault.enabled
    fun protectedChat(c: Chat) = Vault.isProtected(data, c)

    /** Нельзя создать чат защищённого персонажа / с защищённой активной персоной, пока хранилище заблокировано. */
    fun canCreateChat(characterId: String): Boolean {
        val v = data.vault
        return !v.enabled || vaultUnlocked || (characterId !in v.characters && persona.id !in v.personas)
    }

    /**
     * Проверка пароля и расшифровка всех защищённых чатов и персон (PBKDF2 считается в фоне).
     * [onVerified] вызывается сразу после верного пароля, до применения: экран успевает показать анимацию «верно»
     * (применение откладывается на [holdMs]). Чаты и персоны, которые не удалось расшифровать, остаются заглушками.
     */
    fun vaultUnlock(password: String, onVerified: () -> Unit = {}, holdMs: Long = 0L, done: (Boolean) -> Unit) {
        val cfg = data.vault
        if (!cfg.enabled) { done(false); return }
        if (vaultBusy) return
        vaultBusy = true
        val stubs = data.chats.filter { it.locked }
        val pstubs = data.personas.filter { it.locked }
        val pcfg = data.panic
        val provs = data.providers.filter { Vault.keysLocked(it) }
        scope.launch {
            // секретный код стирания, введённый вместо пароля: для экрана всё выглядит как верный пароль, но данные стёрты
            if (withContext(Dispatchers.Default) { Panic.matches(password, pcfg) }) {
                onVerified()
                if (holdMs > 0) delay(holdMs)
                panicWipe()
                vaultBusy = false
                done(true)
                return@launch
            }
            val res = withContext(Dispatchers.Default) {
                val key = Vault.keyFor(password, cfg) ?: return@withContext null
                Pair(Triple(key, stubs.associate { it.id to Vault.unseal(it, key) }, pstubs.associate { it.id to Vault.unsealPersona(it, key) }),
                    provs.associate { it.id to Vault.openKeys(it, key) })
            }
            if (res == null) { vaultBusy = false; done(false); return@launch }
            val (key, opened, openedP) = res.first
            val openedKeys = res.second
            onVerified()
            if (holdMs > 0) delay(holdMs)
            vaultKey = key
            data = data.copy(
                chats = data.chats.map { c -> if (c.locked) opened[c.id] ?: c else c },
                personas = data.personas.map { p -> if (p.locked) openedP[p.id] ?: p else p },
                providers = data.providers.map { openedKeys[it.id] ?: it },
            )
            vaultUnlocked = true
            vaultBusy = false
            // старые записи, сохранённые до шифрования персон, переписываются зашифрованными
            store.save(data, key)
            done(true)
        }
    }

    /** Заблокировать: защищённые чаты в памяти заменяются заглушками, ключ забывается. false = отложено до конца генерации. */
    fun vaultLock(): Boolean {
        if (!vaultUnlocked) return true
        if (generating || impBusy || StoryState.busy != null) { lockPending = true; return false }
        val key = vaultKey ?: return true
        val d = data
        val sealedChats = d.chats.map { c ->
            if (!c.locked && Vault.isProtected(d, c)) { PluginPending.clearChat(c.id); Vault.stub(c, key) } else c
        }
        val sealedPersonas = d.personas.map { p -> if (!p.locked && Vault.isProtected(d, p)) Vault.stubPersona(p, key, d.vault.showIdentity) else p }
        impReset()
        data = d.copy(chats = sealedChats, personas = sealedPersonas, providers = if (d.vault.encKeys) d.providers.map { Vault.sealKeys(it, key) } else d.providers)
        store.save(data, key)
        vaultKey = null; vaultUnlocked = false; lockPending = false
        Vault.clearCache()
        return true
    }

    fun onAppStop() { leftAt = System.currentTimeMillis() }

    fun onAppStart() {
        val v = data.vault
        if (v.enabled && vaultUnlocked && v.autoLockSec >= 0 && System.currentTimeMillis() - leftAt >= v.autoLockSec * 1000L) vaultLock()
    }

    /** Включить шифрование с новым паролем. */
    fun vaultEnable(password: String, input: String, minLen: Int, done: (Boolean) -> Unit) {
        if (vaultBusy || data.vault.enabled) return
        vaultBusy = true
        val base = data.vault.copy(input = input, minLen = minLen)
        scope.launch {
            val made = withContext(Dispatchers.Default) { runCatching { Vault.create(password, base) }.getOrNull() }
            if (made == null) { vaultBusy = false; done(false); return@launch }
            vaultKey = made.second
            vaultUnlocked = true
            update { it.copy(vault = made.first) }
            vaultBusy = false
            done(true)
        }
    }

    /** Смена пароля: все защищённые чаты перешифровываются новым ключом при ближайшей записи. done(null) = готово, иначе текст ошибки. */
    fun vaultChangePassword(old: String, new: String, input: String, done: (String?) -> Unit) {
        val cfg = data.vault
        if (!vaultUnlocked || vaultBusy) return
        if (data.chats.any { it.locked } || data.personas.any { it.locked }) { done("Есть чаты, которые не удалось расшифровать"); return }
        vaultBusy = true
        scope.launch {
            var err: String? = null
            var made: Pair<VaultCfg, ByteArray>? = null
            withContext(Dispatchers.Default) {
                if (Vault.keyFor(old, cfg) == null) err = "Неверный текущий пароль"
                else made = runCatching { Vault.create(new, cfg.copy(input = input)) }.getOrNull()
            }
            val m = made
            if (err != null || m == null) { vaultBusy = false; done(err ?: "Не удалось сменить пароль"); return@launch }
            vaultKey = m.second
            Vault.clearCache()
            update { it.copy(vault = m.first) }
            vaultBusy = false
            done(null)
        }
    }

    /** Выключить шифрование: все чаты (они сейчас расшифрованы) снова пишутся открытыми. */
    fun vaultDisable() {
        if (!vaultUnlocked) return
        update { it.copy(vault = VaultCfg()) }
        vaultKey = null; vaultUnlocked = false; lockPending = false
        Vault.clearCache()
    }

    /** Вход в приложение только по коду. Менять можно только в разблокированном состоянии. */
    fun vaultSetGate(on: Boolean) { if (vaultUnlocked) update { it.copy(vault = it.vault.copy(gate = on)) } }

    /** Шифровать API-ключи паролем: в памяти они открыты, на диск и в бэкап идут зашифрованными (Vault.forDisk). */
    fun vaultSetEncKeys(on: Boolean) { if (vaultUnlocked) update { it.copy(vault = it.vault.copy(encKeys = on)) } }

    /** kind: "persona" | "character" | "chat". Менять область можно только в разблокированном состоянии. */
    fun vaultSetScope(kind: String, id: String, on: Boolean) {
        if (!vaultUnlocked) return
        fun f(l: List<String>) = if (on) (if (id in l) l else l + id) else l - id
        update { d ->
            val v = d.vault
            d.copy(vault = when (kind) {
                "persona" -> v.copy(personas = f(v.personas))
                "character" -> v.copy(characters = f(v.characters))
                else -> v.copy(chats = f(v.chats))
            })
        }
    }
}
