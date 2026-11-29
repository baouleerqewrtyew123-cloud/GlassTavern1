package app.glasstavern

/** Грубая оценка токенов без токенизатора: латиница ≈ 4 символа/токен, кириллица и прочее ≈ 2.2. */
object Tok {
    fun est(s: String): Int {
        if (s.isEmpty()) return 0
        var ascii = 0
        for (c in s) if (c.code < 128) ascii++
        val other = s.length - ascii
        return (ascii / 4.0 + other / 2.2).toInt() + 1
    }
}

/** Итоговые параметры генерации после наложения: пресет → провайдер → персонаж → чат. */
data class Eff(
    val temperature: Double, val topP: Double, val maxTokens: Int, val contextTokens: Int,
    val stream: Boolean, val frequencyPenalty: Double, val presencePenalty: Double,
)

object Gen {
    fun resolve(pre: Preset, prov: Provider, ch: Character?, chat: Chat?): Eff {
        val layers = listOfNotNull(prov.gen, ch?.gen, chat?.gen)
        fun <T> pick(base: T, f: (GenOverrides) -> T?): T { var r = base; for (l in layers) f(l)?.let { r = it }; return r }
        return Eff(
            temperature = pick(pre.temperature) { it.temperature },
            topP = pick(pre.topP) { it.topP },
            maxTokens = pick(pre.maxTokens) { it.maxTokens },
            contextTokens = pick(if (pre.contextTokens > 0) pre.contextTokens else pre.contextChars / 4) { it.contextTokens },
            stream = pick(pre.stream) { it.stream },
            frequencyPenalty = pre.frequencyPenalty, presencePenalty = pre.presencePenalty,
        )
    }
}

/** Строка отчёта о сборке: что вошло в запрос и почему что-то не вошло. status: ok | off | empty | duplicate | trimmed | note-skip */
data class TraceItem(val label: String, val role: String, val chars: Int, val tokens: Int, val status: String)

class Assembly(
    val msgs: List<Msg>,
    val trace: List<TraceItem>,
    /** непустых сообщений истории в чате (до upTo) и сколько из них вошло в запрос */
    val historyTotal: Int, val historyIncluded: Int,
    /** индекс первого сообщения чата, вошедшего в запрос (-1 если истории нет) */
    val firstIncluded: Int,
    val promptTokens: Int, val budgetTokens: Int,
    val trimmed: List<String>,
) {
    val dropped get() = historyTotal - historyIncluded
}

/** Детерминированная сборка промпта: порядок = порядок блоков пресета; заметки автора — по своим позициям. */
object Prompt {
    fun macros(s: String, ch: Character, user: Persona): String =
        s.replace("{{char}}", ch.name, true).replace("{{user}}", user.name, true)
            .replace("<BOT>", ch.name, true).replace("<USER>", user.name, true)

    private fun loreText(chat: Chat, book: Lorebook?, upTo: Int): String {
        if (book == null) return ""
        val recent = chat.messages.take(upTo).takeLast(book.scanDepth).joinToString("\n") { it.text }.lowercase()
        val budget = book.tokenBudget * 4
        val sb = StringBuilder()
        book.entries.filter { it.enabled }.sortedBy { it.order }.forEach { e ->
            val hit = e.constant || e.keys.split(',').map { it.trim().lowercase() }
                .any { it.isNotEmpty() && recent.contains(it) }
            if (hit && e.content.isNotBlank() && sb.length + e.content.length <= budget) {
                sb.append(e.content.trim()).append('\n')
            }
        }
        return sb.toString().trim()
    }

    /** Текст сообщения вместе с приложенными текстовыми файлами. */
    private fun withFiles(text: String, m: Message): String {
        val files = m.attachments.filter { it.kind == "file" && it.text.isNotBlank() }
        if (files.isEmpty()) return text
        val sb = StringBuilder(text)
        files.forEach { sb.append("\n\n[File: ").append(it.name).append("]\n").append(it.text).append("\n[/File]") }
        return sb.toString().trim()
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("\\s+"), " ").trim()

    private class Part(val label: String, val role: String, val text: String, val prio: Int)

    fun assemble(
        chat: Chat, ch: Character, user: Persona, preset: Preset, book: Lorebook?, eff: Eff, globalNote: AuthorNote,
        upTo: Int = chat.messages.size, emotionTag: Boolean = false, impersonate: String? = null,
        injects: List<CtxInject> = emptyList(),
    ): Assembly {
        fun mac(s: String) = macros(s, ch, user)
        fun wrap(b: PromptBlock, value: String): String? {
            if (value.isBlank()) return null
            val t = if (b.content.isNotBlank()) b.content.replace("{{value}}", value) else value
            return mac(t)
        }
        fun personaText(): String {
            val head = if (user.description.isBlank()) "" else "${user.name}: ${user.description.trim()}"
            return listOf(
                head,
                if (user.personality.isBlank()) "" else "${user.name}'s personality: ${user.personality.trim()}",
                if (user.background.isBlank()) "" else "${user.name}'s background: ${user.background.trim()}",
            ).filter { it.isNotBlank() }.joinToString("\n")
        }

        val trace = ArrayList<TraceItem>()
        val seen = HashSet<String>()
        // null в списке = место истории
        val parts = ArrayList<Part?>()
        fun addPart(label: String, role: String, text: String?, prio: Int) {
            if (text == null || text.isBlank()) { trace.add(TraceItem(label, role, 0, 0, "empty")); return }
            val key = norm(text)
            if (!seen.add(key)) { trace.add(TraceItem(label, role, text.length, Tok.est(text), "duplicate")); return }
            parts.add(Part(label, role, text.trim(), prio))
        }

        // заметки автора: общая → персонажа → чата; одинаковые тексты не дублируются
        val userCount = chat.messages.take(upTo).count { it.role == "user" }
        class NoteUse(val label: String, val n: AuthorNote, val text: String)
        val notes = ArrayList<NoteUse>()
        listOf(tr("Заметка: общая") to globalNote, tr("Заметка: персонаж") to ch.note, tr("Заметка: чат") to chat.note).forEach { (lbl, n) ->
            if (!n.enabled || n.text.isBlank()) return@forEach
            val f = n.frequency.coerceAtLeast(1)
            if (userCount % f != 0) { trace.add(TraceItem(lbl, n.role, n.text.length, Tok.est(n.text), "note-skip")); return@forEach }
            val t = mac(n.text).trim()
            if (!seen.add(norm(t))) { trace.add(TraceItem(lbl, n.role, t.length, Tok.est(t), "duplicate")); return@forEach }
            notes.add(NoteUse(lbl, n, t))
        }

        // вставки плагинов (уже отфильтрованы по включённости): идут тем же путём, что заметки автора, поэтому дубликаты и лимит контекста учитываются
        injects.forEach { x ->
            val t = mac(x.text).trim()
            if (t.isBlank()) return@forEach
            if (!seen.add(norm(t))) { trace.add(TraceItem(x.label, x.role, t.length, Tok.est(t), "duplicate")); return@forEach }
            notes.add(NoteUse(x.label, AuthorNote(enabled = true, text = t, position = 1, depth = x.depth, role = x.role), t))
        }

        for (b in preset.blocks) {
            if (!b.enabled) { trace.add(TraceItem(b.name, b.role, 0, 0, "off")); continue }
            val p = b.prio()
            when (b.kind) {
                BlockKind.MAIN -> addPart(b.name, b.role, mac(ch.systemPrompt.ifBlank { b.content }), p)
                BlockKind.CHAR_DESC -> addPart(b.name, b.role, wrap(b, ch.description), p)
                BlockKind.CHAR_PERSONALITY -> addPart(b.name, b.role, wrap(b, ch.personality), p)
                BlockKind.CHAR_BACKGROUND -> addPart(b.name, b.role, wrap(b, ch.background), p)
                BlockKind.CHAR_INSTR -> addPart(b.name, b.role, wrap(b, ch.instructions), p)
                BlockKind.SCENARIO -> addPart(b.name, b.role, wrap(b, ch.scenario), p)
                BlockKind.PERSONA -> addPart(b.name, b.role, wrap(b, personaText()), p)
                BlockKind.PERSONA_INSTR -> addPart(b.name, b.role, wrap(b, user.instructions), p)
                BlockKind.EXAMPLES -> addPart(b.name, b.role, wrap(b, ch.mesExample), p)
                BlockKind.LORE -> addPart(b.name, b.role, wrap(b, loreText(chat, book, upTo)), p)
                BlockKind.POST -> {
                    val a = ch.postHistory.trim(); val c = b.content.trim()
                    val joined = if (norm(a) == norm(c)) a else (a + "\n" + c).trim()
                    addPart(b.name, b.role, mac(joined), p)
                }
                BlockKind.CUSTOM -> addPart(b.name, b.role, mac(b.content), p)
                BlockKind.HISTORY -> {
                    // заметки «перед историей» стоят непосредственно перед ней
                    notes.filter { it.n.position == 0 }.forEach { parts.add(Part(it.label, it.n.role, it.text, 75)) }
                    parts.add(null)
                }
            }
        }
        if (parts.none { it == null }) {
            notes.filter { it.n.position == 0 }.forEach { parts.add(Part(it.label, it.n.role, it.text, 75)) }
            parts.add(null)
        }
        if (emotionTag) parts.add(Part("Emotions", "system", Emotions.INSTRUCTION, 100))
        val chatNotes = notes.filter { it.n.position != 0 }

        // ---- история: с конца, в пределах бюджета
        val budget = (eff.contextTokens - eff.maxTokens).coerceAtLeast(eff.contextTokens / 2).coerceAtLeast(512)
        val visible = chat.messages.withIndex().take(upTo).filter { (_, m) ->
            m.text.isNotBlank() || m.attachments.any { (it.kind == "image" && it.file.isNotBlank()) || (it.kind == "file" && it.text.isNotBlank()) }
        }
        val lastTok = visible.lastOrNull()?.let { Tok.est(withFiles(mac(it.value.text), it.value)) } ?: 0

        fun fixedTokens() = parts.filterNotNull().sumOf { Tok.est(it.text) } + chatNotes.sumOf { Tok.est(it.text) }
        val histMin = maxOf(minOf(budget / 4, 1500), lastTok).coerceAtMost(budget)
        val trimmed = ArrayList<String>()
        // не хватает места под историю: убираем блоки с наименьшим приоритетом (при равенстве — те, что ниже в списке)
        while (fixedTokens() > budget - histMin) {
            val victim = parts.withIndex().filter { it.value != null && it.value!!.prio < 100 }
                .minWithOrNull(compareBy<IndexedValue<Part?>> { it.value!!.prio }.thenByDescending { it.index }) ?: break
            parts.removeAt(victim.index)
            trimmed.add(victim.value!!.label)
        }
        val fixed = fixedTokens()
        var left = (budget - fixed).coerceAtLeast(0)
        val hist = ArrayList<Msg>()
        var imageMsgs = 0
        var firstIdx = -1
        var included = 0
        for ((idx, m) in visible.asReversed()) {
            val t = withFiles(mac(m.text), m)
            val tk = Tok.est(t)
            val imgs = m.attachments.filter { it.kind == "image" && it.file.isNotBlank() }.map { it.file }
            if (tk > left && hist.isNotEmpty()) break
            left -= tk
            val use = if (imgs.isNotEmpty() && imageMsgs < 3) { imageMsgs++; imgs } else emptyList()
            hist.add(Msg(m.role, t, use)); included++; firstIdx = idx
        }
        hist.reverse()

        // заметки «в чате»: depth сообщений от конца; одинаковая глубина сохраняет порядок
        val ins = chatNotes.mapIndexed { i, n -> Triple((hist.size - n.n.depth.coerceAtLeast(0)).coerceIn(0, hist.size), i, n) }
            .sortedWith(compareByDescending<Triple<Int, Int, NoteUse>> { it.first }.thenByDescending { it.second })
        for ((pos, _, n) in ins) hist.add(pos, Msg(n.n.role, n.text))

        // ---- склейка + слияние соседних system-сообщений
        val out = ArrayList<Msg>()
        fun add(p: Msg) {
            val last = out.lastOrNull()
            if (last != null && last.role == "system" && p.role == "system" && last.images.isEmpty() && p.images.isEmpty()) {
                out[out.lastIndex] = Msg("system", last.text + "\n\n" + p.text)
            } else out.add(p)
        }
        for (p in parts) if (p == null) hist.forEach { add(it) } else add(Msg(p.role, p.text))
        if (impersonate != null) add(Msg("user", mac(impersonate)))
        else if (out.none { it.role != "system" }) out.add(Msg("user", "Start."))

        // отчёт о том, что реально ушло в запрос
        parts.filterNotNull().forEach { trace.add(TraceItem(it.label, it.role, it.text.length, Tok.est(it.text), "ok")) }
        chatNotes.forEach { trace.add(TraceItem(it.label, it.n.role, it.text.length, Tok.est(it.text), "ok")) }
        trimmed.forEach { trace.add(TraceItem(it, "", 0, 0, "trimmed")) }
        return Assembly(out, trace, visible.size, included, firstIdx, fixed + (budget - fixed - left).coerceAtLeast(0), budget, trimmed)
    }
}
