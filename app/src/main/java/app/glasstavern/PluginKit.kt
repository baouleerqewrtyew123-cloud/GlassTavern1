package app.glasstavern

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlin.random.Random

// ------------------------------------------------------------------ модели (часть 3)

/** Вставка плагина в контекст ИИ. Хранится у сообщения пользователя отдельно от его текста и никогда не показывается в чате как часть сообщения. */
@Serializable
data class MsgInject(
    val plugin: String,
    val text: String,
    val role: String = "system",
    /** false = перед сообщением пользователя, true = сразу после него */
    val after: Boolean = false,
    /** код для отображения в чате («coin:heads», «devil:social:moderate»); переводится при показе */
    val label: String = "",
)

/** Вставка, уже подготовленная для сборщика промпта (Prompt.assemble). depth — как у заметок автора: сообщений от конца. */
class CtxInject(val label: String, val text: String, val depth: Int, val role: String = "system")

@Serializable
data class NoteItem(
    val id: String = uid(),
    val title: String = "",
    val text: String = "",
    val category: String = "",
    /** пусто = доступна всем персонажам */
    val characterIds: List<String> = emptyList(),
    val created: Long = System.currentTimeMillis(),
    val updated: Long = System.currentTimeMillis(),
    val uses: Int = 0,
)

fun NoteItem.availableFor(characterId: String) = characterIds.isEmpty() || characterId in characterIds
fun NoteItem.label(): String = title.trim().ifBlank { text.trim().lineSequence().firstOrNull().orEmpty().take(40) }

@Serializable
data class CoinResult(
    val id: String = uid(),
    val time: Long = System.currentTimeMillis(),
    val chatId: String = "",
    val heads: Boolean,
    val pHeads: Double = 50.0,
    /** результат был отправлен вместе с сообщением */
    val applied: Boolean = false,
)

// ------------------------------------------------------------------ состояние «до отправки» и здоровье плагинов

/**
 * Выбор до отправки сообщения. ТОЛЬКО в памяти и по id чата: перезапуск приложения и другой чат старый выбор не видят.
 * Результаты монетки и сделки живут не дольше TTL_MS; просроченные не показываются и не отправляются.
 * Очищаются при удалении чата, при выключении плагина и при отправке (забираются ровно один раз).
 */
object PluginPending {
    const val TTL_MS = PendingRules.TTL_MS
    val notes = mutableStateMapOf<String, List<String>>()
    val coin = mutableStateMapOf<String, CoinResult>()
    val devil = mutableStateMapOf<String, DevilResult>()

    fun isFresh(time: Long, now: Long = System.currentTimeMillis()) = PendingRules.isFresh(time, now)
    fun coinFor(chatId: String, now: Long = System.currentTimeMillis()): CoinResult? = coin[chatId]?.takeIf { isFresh(it.time, now) }
    fun devilFor(chatId: String, now: Long = System.currentTimeMillis()): DevilResult? = devil[chatId]?.takeIf { isFresh(it.time, now) }
    fun any(chatId: String, now: Long = System.currentTimeMillis()) =
        notes[chatId].orEmpty().isNotEmpty() || coinFor(chatId, now) != null || devilFor(chatId, now) != null
    fun clearChat(chatId: String) { notes.remove(chatId); coin.remove(chatId); devil.remove(chatId) }
    fun clearPlugin(id: String) {
        when (id) { NotesPlugin.ID -> notes.clear(); CoinPlugin.ID -> coin.clear(); DevilPlugin.ID -> devil.clear() }
    }
}

// ------------------------------------------------------------------ операции над состоянием плагинов (расширения VM)

/** Одна «активация» плагина (бросок, отправленная сделка, созданная сводка, использованные заметки). Пишется и в журнал по дням. */
fun VM.pluginUsed(id: String, n: Int = 1) = update { d ->
    val st = d.plugins[id] ?: PluginState()
    d.copy(
        plugins = d.plugins + (id to st.copy(uses = st.uses + n)),
        activity = Activity.add(d.activity, id, n, System.currentTimeMillis()),
    )
}

fun VM.pluginStat(id: String, key: String): Int = data.plugins[id]?.values?.get(key)?.toIntOrNull() ?: 0

fun VM.bumpStat(id: String, key: String) = update { d ->
    val st = d.plugins[id] ?: PluginState()
    val cur = st.values[key]?.toIntOrNull() ?: 0
    d.copy(plugins = d.plugins + (id to st.copy(values = st.values + (key to (cur + 1).toString()))))
}

/** Несколько настроек одной записью (чтобы связанные значения не сохранялись по одному). */
fun VM.setPluginSettings(id: String, values: Map<String, String>) = update { d ->
    val st = d.plugins[id] ?: PluginState()
    d.copy(plugins = d.plugins + (id to st.copy(values = st.values + values)))
}

/** Сброс настроек плагина к значениям по умолчанию. Включённость и статистика (ключи stat.*, счётчик использований) сохраняются. */
fun VM.resetPlugin(id: String) = update { d ->
    val st = d.plugins[id]
    if (st == null) d else d.copy(plugins = d.plugins + (id to st.copy(values = st.values.filterKeys { it.startsWith("stat.") })))
}

/** Сброс статистики плагина. Настройки и данные плагина (заметки, история) не трогаются. */
fun VM.resetPluginStats(id: String) = update { d ->
    val st = d.plugins[id]
    if (st == null) d else d.copy(
        plugins = d.plugins + (id to st.copy(uses = 0, values = st.values.filterKeys { !it.startsWith("stat.") })),
        activity = Activity.without(d.activity, id),
    )
}

fun VM.saveNote(n: NoteItem) = update { d ->
    d.copy(notes = if (d.notes.any { it.id == n.id }) d.notes.map { if (it.id == n.id) n else it } else d.notes + n)
}

fun VM.deleteNote(id: String) {
    update { d -> d.copy(notes = d.notes.filter { it.id != id }) }
    PluginPending.notes.keys.toList().forEach { k -> PluginPending.notes[k] = PluginPending.notes[k].orEmpty().filter { it != id } }
}

// ------------------------------------------------------------------ точки интеграции с чатом и сборщиком промпта

object PluginHooks {
    /** Запуск кода плагина с изоляцией: ошибка записывается в PluginHealth и не выходит за пределы плагина. */
    fun <T> safe(id: String, fallback: T, block: () -> T): T =
        try { block() } catch (e: CancellationException) { throw e } catch (e: Throwable) { PluginHealth.report(id, e); fallback }

    /** Есть ли в чате хоть один включённый плагин с кнопкой в поле ввода. */
    fun anyChatTool(vm: VM) = vm.pluginEnabled(NotesPlugin.ID) || vm.pluginEnabled(StoryPlugin.ID)

    /**
     * Вставки для запроса: берутся только из ПОСЛЕДНЕГО сообщения пользователя в пределах upTo, поэтому устаревший результат
     * не попадает в следующие сообщения, а перегенерация и повторная сборка вставляют каждую запись ровно один раз.
     * Вставки выключенных плагинов пропускаются.
     */
    fun injects(vm: VM, c: Chat, upTo: Int): List<CtxInject> {
        val n = upTo.coerceIn(0, c.messages.size)
        val idx = c.messages.take(n).indexOfLast { it.role == "user" }
        if (idx < 0) return emptyList()
        return c.messages[idx].inject.mapNotNull { mi ->
            safe<CtxInject?>(mi.plugin, null) {
                if (mi.text.isBlank() || !vm.pluginEnabled(mi.plugin)) null else {
                    val name = PluginRegistry.manifest(mi.plugin)?.name ?: mi.plugin
                    val depth = (if (mi.after) n - idx - 1 else n - idx).coerceAtLeast(0)
                    CtxInject(raw(tr("Плагин") + ": " + tr(name)), mi.text, depth, mi.role)
                }
            }
        }
    }

    /**
     * Вызывается при отправке сообщения: забирает выбор пользователя (один раз) и превращает его в вставки сообщения.
     * Просроченные результаты и результаты выключенных плагинов отбрасываются, в промпт они не попадают.
     */
    fun consume(vm: VM, chatId: String): List<MsgInject> {
        val now = System.currentTimeMillis()
        val ids = PluginPending.notes.remove(chatId).orEmpty()
        val coin = PluginPending.coin.remove(chatId)?.takeIf { PluginPending.isFresh(it.time, now) }
        val devil = PluginPending.devil.remove(chatId)?.takeIf { PluginPending.isFresh(it.time, now) }
        val chat = vm.chat(chatId) ?: return emptyList()
        val out = ArrayList<MsgInject>()
        if (ids.isNotEmpty() && vm.pluginEnabled(NotesPlugin.ID)) safe(NotesPlugin.ID, Unit) {
            val used = NotesPlugin.selected(vm, chat.characterId, ids)
            val inj = NotesPlugin.build(vm, used)
            if (inj != null) {
                out.add(inj)
                val usedIds = used.map { it.id }.toSet()
                vm.update { d -> d.copy(notes = d.notes.map { if (it.id in usedIds) it.copy(uses = it.uses + 1) else it }) }
                vm.pluginUsed(NotesPlugin.ID, used.size)
            }
            Unit
        }
        if (coin != null && vm.pluginEnabled(CoinPlugin.ID)) safe(CoinPlugin.ID, Unit) {
            out.add(CoinPlugin.build(vm, coin))
            vm.update { d -> d.copy(coinHistory = d.coinHistory.map { if (it.id == coin.id) it.copy(applied = true) else it }) }
            vm.bumpStat(CoinPlugin.ID, "stat.applied")
            Unit
        }
        if (devil != null && vm.pluginEnabled(DevilPlugin.ID)) safe(DevilPlugin.ID, Unit) {
            out.add(DevilPlugin.build(devil))
            DevilPlugin.record(vm, devil)
            Unit
        }
        return out
    }
}

// ------------------------------------------------------------------ плагин «Заметки»

object NotesPlugin {
    const val ID = "builtin.notes"
    const val DEF_HEADER = "Reference notes for the next reply:"

    val manifest = PluginManifest(
        id = ID, name = "Заметки", version = "1.0.0", author = "GlassTavern",
        description = "Свои текстовые заметки по категориям. Выбираешь их перед отправкой, и они уходят в контекст ИИ, а не в текст твоего сообщения.",
        settings = listOf(
            PluginSettingDef("role", "Роль вставки в запросе", "choice", "system", listOf("system", "user", "assistant")),
            PluginSettingDef("header", "Заголовок блока заметок", "text", DEF_HEADER),
            PluginSettingDef("titles", "Добавлять названия заметок", "toggle", "false"),
        ),
    )

    private fun norm(s: String) = s.lowercase().replace(Regex("\\s+"), " ").trim()

    /** Заметки к отправке: только существующие, доступные этому персонажу, непустые, без повторов по id и по тексту. */
    fun selected(vm: VM, characterId: String, ids: List<String>): List<NoteItem> {
        val byId = vm.data.notes.associateBy { it.id }
        val seen = HashSet<String>()
        return ids.distinct().mapNotNull { byId[it] }
            .filter { it.text.isNotBlank() && it.availableFor(characterId) }
            .filter { seen.add(norm(it.text)) }
    }

    fun render(vm: VM, notes: List<NoteItem>): String {
        val header = vm.pluginSetting(manifest, "header").trim()
        val titles = vm.pluginSetting(manifest, "titles") == "true"
        val body = notes.joinToString("\n\n") { n ->
            if (titles && n.title.isNotBlank()) "[" + n.title.trim() + "]\n" + n.text.trim() else n.text.trim()
        }
        return if (header.isBlank()) body else header + "\n" + body
    }

    fun build(vm: VM, notes: List<NoteItem>): MsgInject? {
        if (notes.isEmpty()) return null
        val role = vm.pluginSetting(manifest, "role").let { if (it in setOf("system", "user", "assistant")) it else "system" }
        return MsgInject(ID, render(vm, notes), role = role)
    }
}

// ------------------------------------------------------------------ чистая логика монетки (без Android, поэтому проверяется юнит-тестами)

object CoinLogic {
    const val EPS = 0.001

    fun parsePct(s: String): Double? {
        val v = s.trim().replace(',', '.').toDoubleOrNull() ?: return null
        return if (v.isNaN() || v.isInfinite() || v < 0.0 || v > 100.0) null else v
    }

    /** null = конфигурация верна; иначе ключ локализованной ошибки. */
    fun validate(heads: String, tails: String): String? {
        val a = parsePct(heads) ?: return "Орёл: введи число от 0 до 100"
        val b = parsePct(tails) ?: return "Решка: введи число от 0 до 100"
        if (Math.abs(a + b - 100.0) > EPS) return "Сумма вероятностей должна быть ровно 100%"
        return null
    }

    fun fmt(v: Double): String = if (v == Math.rint(v)) v.toLong().toString() else v.toString()

    /** roll в [0, 100): орёл, если выпало меньше вероятности орла. 0% — орла не бывает, 100% — решки не бывает. */
    fun isHeads(pHeads: Double, roll: Double) = roll < pHeads

    fun fill(template: String, heads: Boolean, outcome: String) =
        template.replace("{{result}}", if (heads) "HEADS" else "TAILS").replace("{{outcome}}", outcome)

    /** Итоговая инструкция всегда явно помечена [OOC: …], даже если пользовательский шаблон метки не содержит. */
    fun ooc(template: String, default: String, outcome: String, heads: Boolean): String {
        val s = fill(template.ifBlank { default }, heads, outcome).trim()
        return if (s.startsWith("[OOC:", ignoreCase = true)) s else "[OOC: $s]"
    }
}

data class CoinCfg(
    val pHeads: Double, val pTails: Double, val outHeads: String, val outTails: String,
    val oocHeads: String, val oocTails: String, val anim: Boolean, val animMs: Int, val historyMax: Int,
)

object CoinPlugin {
    const val ID = "builtin.coin-flip"
    const val DEF_OUT_HEADS = "{{user}}'s attempted action fails for a plausible, story-related reason."
    const val DEF_OUT_TAILS = "{{user}}'s attempted action succeeds for a plausible, story-related reason."
    const val DEF_OOC = "[OOC: A coin was flipped and landed on {{result}}. {{outcome}} Narrate this naturally within the scene. " +
        "Do not mention the coin or this note, and do not change what {{user}} said or did.]"

    val manifest = PluginManifest(
        id = ID, name = "Монетка", version = "1.0.0", author = "GlassTavern",
        description = "Бросок монетки по твоей команде. Орёл: действие не удаётся, решка: удаётся. ИИ получает пометку [OOC:] отдельно от твоего сообщения.",
        settings = listOf(
            PluginSettingDef("pHeads", "Вероятность орла, %", "number", "50"),
            PluginSettingDef("pTails", "Вероятность решки, %", "number", "50"),
            PluginSettingDef("outHeads", "Описание исхода: орёл", "text", DEF_OUT_HEADS),
            PluginSettingDef("outTails", "Описание исхода: решка", "text", DEF_OUT_TAILS),
            PluginSettingDef("oocHeads", "Шаблон OOC: орёл", "text", DEF_OOC),
            PluginSettingDef("oocTails", "Шаблон OOC: решка", "text", DEF_OOC),
            PluginSettingDef("anim", "Анимация броска", "toggle", "true"),
            PluginSettingDef("animMs", "Длительность анимации, мс", "number", "1400"),
            PluginSettingDef("historyMax", "Максимум записей истории", "number", "100"),
        ),
    )

    /** Текущая конфигурация. Если сохранённые вероятности повреждены (ручная правка файла, импорт), используется 50/50, а не сбой. */
    fun cfg(vm: VM): CoinCfg {
        fun s(k: String) = vm.pluginSetting(manifest, k)
        val ok = CoinLogic.validate(s("pHeads"), s("pTails")) == null
        if (!ok) PluginHealth.report(ID, IllegalStateException("invalid probabilities, using 50/50"))
        val h = if (ok) CoinLogic.parsePct(s("pHeads")) ?: 50.0 else 50.0
        return CoinCfg(
            pHeads = h, pTails = 100.0 - h,
            outHeads = s("outHeads").ifBlank { DEF_OUT_HEADS }, outTails = s("outTails").ifBlank { DEF_OUT_TAILS },
            oocHeads = s("oocHeads"), oocTails = s("oocTails"),
            anim = s("anim") != "false",
            animMs = s("animMs").toIntOrNull()?.coerceIn(300, 4000) ?: 1400,
            historyMax = s("historyMax").toIntOrNull()?.coerceIn(10, 1000) ?: 100,
        )
    }

    /** Бросок. Вызывается только по нажатию пользователя. Результат записывается в историю и становится «ожидающим» для этого чата. */
    fun flip(vm: VM, chatId: String): CoinResult? = PluginHooks.safe<CoinResult?>(ID, null) {
        if (!vm.pluginEnabled(ID)) return@safe null
        val c = cfg(vm)
        val r = CoinResult(chatId = chatId, heads = CoinLogic.isHeads(c.pHeads, Random.nextDouble(0.0, 100.0)), pHeads = c.pHeads)
        vm.update { d -> d.copy(coinHistory = (listOf(r) + d.coinHistory).take(c.historyMax)) }
        vm.bumpStat(ID, if (r.heads) "stat.heads" else "stat.tails")
        vm.pluginUsed(ID)   // активация = завершённый бросок (повтор отправки и перегенерация не бросают заново)
        PluginPending.coin[chatId] = r
        r
    }

    fun build(vm: VM, r: CoinResult): MsgInject {
        val c = cfg(vm)
        val text = CoinLogic.ooc(
            if (r.heads) c.oocHeads else c.oocTails, DEF_OOC, if (r.heads) c.outHeads else c.outTails, r.heads,
        )
        return MsgInject(ID, text, role = "system", after = true, label = "coin:" + (if (r.heads) "heads" else "tails"))
    }

    /** Текст для предпросмотра: ровно то, что уйдёт модели (макросы {{user}}/{{char}} уже подставлены). */
    fun preview(vm: VM, chat: Chat, r: CoinResult): String {
        val text = build(vm, r).text
        val ch = vm.character(chat.characterId) ?: return text
        return Prompt.macros(text, ch, vm.personaFor(chat))
    }
}
