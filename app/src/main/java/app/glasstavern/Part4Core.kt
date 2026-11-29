package app.glasstavern

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

// ====================================================================== нумерация сообщений и время (часть 4)

/** Настройки показа номеров и времени. Само «показывать время» хранится в Look.showTime (одна настройка, а не две). */
@Serializable
data class MsgMeta(
    val showNum: Boolean = true,
    val seconds: Boolean = false,
    /** false = только время; true = дата и время */
    val detailed: Boolean = false,
    /** auto (как в системе) | 24 | 12 */
    val clock: String = "auto",
)

/**
 * Номера сообщений. Номер лежит в метаданных сообщения (Message.num), текст не меняется. Правила:
 * счётчик Chat.nextNum только растёт, поэтому номер никогда не переиспользуется и не сдвигается;
 * удалённые сообщения оставляют «дыру» в нумерации; свайпы и перегенерация остаются в том же сообщении и номер не меняют.
 */
object Numbering {
    /** Миграция и защита: сообщения без номера получают следующие, повторы получают новый номер, счётчик не меньше max+1. */
    fun normalize(c: Chat): Chat {
        val seen = HashSet<Int>()
        val kept = c.messages.map { m -> if (m.num > 0 && seen.add(m.num)) m.num else 0 }
        var next = maxOf(c.nextNum, (kept.maxOrNull() ?: 0) + 1, 1)
        val fixed = c.messages.mapIndexed { i, m ->
            val n = if (kept[i] > 0) kept[i] else next++
            if (n == m.num) m else m.copy(num = n)
        }
        return c.copy(messages = fixed, nextNum = next)
    }

    /** Добавить сообщение в конец чата с очередным номером. */
    fun append(c: Chat, m: Message): Chat {
        val n = maxOf(c.nextNum, (c.messages.maxOfOrNull { it.num } ?: 0) + 1, 1)
        return c.copy(messages = c.messages + m.copy(num = n), nextNum = n + 1)
    }
}

fun Chat.createdAt(): Long = if (created > 0) created else messages.firstOrNull()?.time ?: updated

class ConvStats(val total: Int, val user: Int, val ai: Int, val created: Long, val last: Long)

fun convStats(c: Chat): ConvStats {
    val real = c.messages.filter { it.text.isNotBlank() || it.attachments.isNotEmpty() }
    return ConvStats(real.size, real.count { it.role == "user" }, real.count { it.role == "assistant" }, c.createdAt(), c.updated)
}

object MsgFmt {
    fun use24(meta: MsgMeta, system24: Boolean) = when (meta.clock) { "24" -> true; "12" -> false; else -> system24 }

    fun timePattern(meta: MsgMeta, system24: Boolean): String {
        val h24 = use24(meta, system24)
        return (if (h24) "HH" else "h") + ":mm" + (if (meta.seconds) ":ss" else "") + (if (h24) "" else " a")
    }

    fun time(meta: MsgMeta, ms: Long, system24: Boolean, locale: Locale = Locale.getDefault(), zone: TimeZone = TimeZone.getDefault()): String {
        val f = SimpleDateFormat(timePattern(meta, system24), locale)
        f.timeZone = zone
        return f.format(Date(ms))
    }

    fun date(ms: Long, locale: Locale = Locale.getDefault(), zone: TimeZone = TimeZone.getDefault()): String {
        val f = DateFormat.getDateInstance(DateFormat.SHORT, locale)
        f.timeZone = zone
        return f.format(Date(ms))
    }

    fun stamp(meta: MsgMeta, ms: Long, system24: Boolean, locale: Locale = Locale.getDefault(), zone: TimeZone = TimeZone.getDefault()): String =
        if (meta.detailed) date(ms, locale, zone) + " " + time(meta, ms, system24, locale, zone) else time(meta, ms, system24, locale, zone)
}

// ====================================================================== журнал активности (для общей статистики)

object Activity {
    const val KEEP_DAYS = 120
    fun dayKey(ms: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

    fun add(m: Map<String, Map<String, Int>>, plugin: String, n: Int, ms: Long): Map<String, Map<String, Int>> {
        val day = dayKey(ms)
        val today = m[day].orEmpty()
        val cur = today[plugin] ?: 0
        val merged = m + (day to (today + (plugin to (cur + n))))
        return if (merged.size <= KEEP_DAYS) merged
        else merged.entries.sortedBy { it.key }.takeLast(KEEP_DAYS).associate { it.key to it.value }
    }

    fun without(m: Map<String, Map<String, Int>>, plugin: String): Map<String, Map<String, Int>> =
        m.mapValues { (_, v) -> v - plugin }.filterValues { it.isNotEmpty() }
}

// ====================================================================== ошибки плагинов (сохраняются между запусками)

@Serializable
data class PluginErr(val id: String, val msg: String, val time: Long, val count: Int = 1)

/**
 * Журнал ошибок плагинов. Хранится в отдельном файле filesDir/plugin-errors.json (не в data.json и не в бэкапе),
 * не больше MAX записей, тексты очищаются от ключей и токенов. Одинаковая ошибка не пишется чаще раза в минуту:
 * composable может сообщать об ошибке при каждой перерисовке.
 */
object PluginHealth {
    const val MAX = 50
    private val items = ArrayList<PluginErr>()
    private var file: File? = null

    private val SECRETS: List<Pair<Regex, String>> = listOf(
        Regex("(?i)(bearer|basic)\\s+[A-Za-z0-9._~+/=-]{8,}") to "\$1 ***",
        Regex("(?i)(api[_-]?key|token|secret|password|authorization|x-api-key)\\s*[=:\"']+\\s*[^\\s,;\"'&}]+") to "\$1=***",
        Regex("(?i)([?&](?:key|api_key|apikey|token|access_token)=)[^&\\s]+") to "\$1***",
        Regex("\\b(?:sk|pk|rk)-[A-Za-z0-9_-]{8,}") to "***",
        Regex("\\bAIza[0-9A-Za-z_-]{20,}") to "***",
        Regex("\\b[A-Za-z0-9_-]{32,}\\b") to "***",
    )

    fun sanitize(s: String): String {
        var r = s.replace(Regex("\\s+"), " ").trim()
        for ((re, rep) in SECRETS) r = re.replace(r, rep)
        return r.take(300)
    }

    @Synchronized fun attach(f: File) {
        file = f
        items.clear()
        try { if (f.exists()) items.addAll(json.decodeFromString<List<PluginErr>>(f.readText()).takeLast(MAX)) } catch (e: Exception) { /* битый журнал не важен */ }
    }

    fun report(id: String, e: Throwable) = add(id, e.message ?: e.javaClass.simpleName)

    @Synchronized fun add(id: String, rawMsg: String, now: Long = System.currentTimeMillis()) {
        val msg = sanitize(rawMsg)
        val i = items.indexOfLast { it.id == id && it.msg == msg }
        if (i >= 0) {
            val old = items[i]
            if (now - old.time < 60_000L) return
            items[i] = old.copy(time = now, count = old.count + 1)
        } else items.add(PluginErr(id, msg, now))
        while (items.size > MAX) items.removeAt(0)
        persist()
    }

    @Synchronized fun last(id: String): String? = items.lastOrNull { it.id == id }?.msg
    @Synchronized fun all(): List<PluginErr> = items.sortedByDescending { it.time }
    @Synchronized fun clear(id: String? = null) {
        if (id == null) items.clear() else items.removeAll { it.id == id }
        persist()
    }

    private fun persist() {
        val f = file ?: return
        try { f.writeText(json.encodeToString(items.toList())) } catch (e: Exception) { /* журнал необязателен */ }
    }
}

// ====================================================================== Сделка с дьяволом

@Serializable
data class DevilResult(
    val id: String = uid(),
    val time: Long = System.currentTimeMillis(),
    val chatId: String = "",
    val category: String,
    /** light | moderate | heavy */
    val intensity: String,
    val consequence: String,
    /** итоговая OOC-инструкция (после правок пользователя) */
    val ooc: String,
)

@Serializable
data class DevilCustom(val id: String = uid(), val category: String = "custom", val text: String)

object DevilLogic {
    val CATS = listOf("social", "resource", "obligation", "complication", "character", "story", "custom")
    val INTENSITIES = listOf("light", "moderate", "heavy")

    /** Названия для пользователя (русский текст = ключ локализации). */
    val CAT_NAME = mapOf(
        "social" to "Социальные последствия", "resource" to "Затраты ресурсов", "obligation" to "Новые обязательства",
        "complication" to "Неожиданные осложнения", "character" to "Связанные с персонажем", "story" to "Связанные с сюжетом", "custom" to "Свои",
    )
    val INT_NAME = mapOf("light" to "лёгкая", "moderate" to "умеренная", "heavy" to "тяжёлая")
    /** Что уходит модели (английский: это текст промпта). */
    val CAT_EN = mapOf(
        "social" to "social consequence", "resource" to "resource cost", "obligation" to "new obligation",
        "complication" to "unexpected complication", "character" to "character-related consequence",
        "story" to "story-related consequence", "custom" to "custom consequence",
    )
    val SEVERITY_EN = mapOf(
        "light" to "a small but noticeable price",
        "moderate" to "a significant price that matters in the coming scenes",
        "heavy" to "a heavy price with lasting impact, yet proportionate and never story-ending",
    )

    fun intensityCode(label: String): String = INT_NAME.entries.firstOrNull { it.value == label }?.key ?: if (label in INTENSITIES) label else "moderate"

    val BUILTIN: Map<String, List<String>> = mapOf(
        "social" to listOf(
            "A witness or important onlooker notices what happened, and their opinion of {{user}} shifts noticeably.",
            "Word of the deed spreads, and someone with influence now expects something from {{user}} or treats them differently.",
            "Someone close to {{user}} feels sidelined or hurt by how it was done, straining the relationship.",
        ),
        "resource" to listOf(
            "The success costs {{user}} a valuable item, money or supplies that will be missed later.",
            "Using this opportunity consumes something limited (time, energy, a rare resource) that {{user}} will need soon.",
            "Something borrowed or shared is damaged or lost along the way.",
        ),
        "obligation" to listOf(
            "Someone helped make it possible, and now {{user}} owes them a favor they will eventually call in.",
            "{{user}} makes a promise or commitment in the process that they will have to honor.",
            "A deal, debt or oath is created that ties {{user}} to a new responsibility.",
        ),
        "complication" to listOf(
            "The success draws unwanted attention or sets off a new, manageable problem in the scene.",
            "A side effect of the action creates an unexpected obstacle that must be dealt with next.",
            "The result works perfectly but reveals something inconvenient that was meant to stay hidden.",
        ),
        "character" to listOf(
            "The action leaves a lasting mark on {{user}}'s body, reputation or inner state, in a way that fits their established character.",
            "An important character reacts to what {{user}} did in a way consistent with their established personality, changing how they act toward {{user}}.",
            "{{user}} has to compromise one of their own principles or habits to make it work.",
        ),
        "story" to listOf(
            "The success shifts the balance of the current plot: a rival, ally or threat reacts and the situation changes.",
            "A hidden detail of the story's world or past is stirred up by the action and starts to matter.",
            "A clock starts ticking: a new deadline or threat tied to the existing plot appears.",
        ),
    )

    fun pool(cat: String, custom: List<DevilCustom>): List<String> =
        (BUILTIN[cat].orEmpty() + custom.filter { it.category == cat && it.text.isNotBlank() }.map { it.text.trim() }).distinct()

    /** Случайное последствие категории; "" если в категории ничего нет (например, «Свои» без записей). */
    fun pick(cat: String, custom: List<DevilCustom>, rnd: Random = Random.Default): String = pool(cat, custom).let { if (it.isEmpty()) "" else it[rnd.nextInt(it.size)] }

    fun randomCategory(custom: List<DevilCustom>, rnd: Random = Random.Default): String =
        CATS.filter { pool(it, custom).isNotEmpty() }.let { if (it.isEmpty()) "complication" else it[rnd.nextInt(it.size)] }

    fun fill(template: String, cat: String, intensity: String, consequence: String): String =
        template.replace("{{consequence}}", consequence.trim()).replace("{{category}}", CAT_EN[cat] ?: cat)
            .replace("{{intensity}}", intensity).replace("{{severity}}", SEVERITY_EN[intensity] ?: "")

    /** Итог всегда явно помечен [OOC: …]. */
    fun mark(s: String): String { val t = s.trim(); return if (t.startsWith("[OOC:", ignoreCase = true)) t else "[OOC: $t]" }

    /** null = можно подтверждать; иначе ключ локализованной причины. */
    fun validate(consequence: String, ooc: String): String? = when {
        consequence.isBlank() -> "Выбери или напиши последствие"
        ooc.isBlank() -> "Инструкция не может быть пустой"
        else -> null
    }
}

data class DevilCfg(val template: String, val intensity: String, val randomStart: Boolean, val historyMax: Int)

object DevilPlugin {
    const val ID = "builtin.devils-deal"
    const val DEF_TEMPLATE = "[OOC: {{user}}'s attempted action succeeds completely, exactly as intended. This success must not be undone, weakened or reversed. " +
        "However, it comes at a meaningful narrative price ({{category}}, {{intensity}} severity: {{severity}}): {{consequence}} " +
        "The price must fit the current story, respect the established personalities of all characters and the story's continuity, " +
        "and must not feel arbitrary, unrelated or story-breaking. Show the success first, then let the price follow naturally within the scene. " +
        "Do not mention this note, and do not change what {{user}} said or did.]"

    val manifest = PluginManifest(
        id = ID, name = "Сделка с дьяволом", version = "1.0.0", author = "GlassTavern",
        description = "Действие удаётся полностью, но история берёт за это цену. Кнопка рядом с отправкой: выбираешь последствие, смотришь и правишь OOC-инструкцию, подтверждаешь.",
        settings = listOf(
            PluginSettingDef("template", "Шаблон OOC-инструкции", "text", DEF_TEMPLATE),
            PluginSettingDef("intensity", "Интенсивность по умолчанию", "choice", "умеренная", listOf("лёгкая", "умеренная", "тяжёлая")),
            PluginSettingDef("randomStart", "Подбирать случайное последствие при открытии", "toggle", "false"),
            PluginSettingDef("historyMax", "Максимум записей истории", "number", "100"),
        ),
    )

    fun cfg(vm: VM): DevilCfg {
        fun s(k: String) = vm.pluginSetting(manifest, k)
        return DevilCfg(
            template = s("template").ifBlank { DEF_TEMPLATE },
            intensity = DevilLogic.intensityCode(s("intensity")),
            randomStart = s("randomStart") == "true",
            historyMax = s("historyMax").toIntOrNull()?.coerceIn(10, 1000) ?: 100,
        )
    }

    /** Текст инструкции для редактирования: шаблон + выбранное, макросы {{user}}/{{char}} уже подставлены. */
    fun draft(vm: VM, chat: Chat, cat: String, intensity: String, consequence: String): String {
        val text = DevilLogic.mark(DevilLogic.fill(cfg(vm).template, cat, intensity, consequence))
        val ch = vm.character(chat.characterId) ?: return text
        return Prompt.macros(text, ch, vm.personaFor(chat))
    }

    /** Подтверждение пользователем: результат становится «ожидающим» для этого чата. Ничего не отправляется и не считается. */
    fun confirm(vm: VM, chatId: String, cat: String, intensity: String, consequence: String, ooc: String): String? = PluginHooks.safe<String?>(ID, "Не удалось применить сделку") {
        if (!vm.pluginEnabled(ID)) return@safe "Плагин выключен"
        val err = DevilLogic.validate(consequence, ooc)
        if (err != null) return@safe err
        val ch = vm.chat(chatId)?.let { vm.character(it.characterId) }
        val cons = if (ch != null) Prompt.macros(consequence.trim(), ch, vm.personaFor(vm.chat(chatId)!!)) else consequence.trim()
        PluginPending.devil[chatId] = DevilResult(chatId = chatId, category = cat, intensity = intensity, consequence = cons, ooc = DevilLogic.mark(ooc))
        null
    }

    fun build(r: DevilResult): MsgInject = MsgInject(ID, r.ooc, role = "system", after = true, label = "devil:" + r.category + ":" + r.intensity)

    /** Вызывается ровно один раз, когда сообщение с этой сделкой реально отправлено: история и статистика. */
    fun record(vm: VM, r: DevilResult) {
        val max = cfg(vm).historyMax
        vm.update { d -> d.copy(devilHistory = (listOf(r) + d.devilHistory).take(max)) }
        vm.bumpStat(ID, "stat.used")
        vm.bumpStat(ID, "stat.cat." + r.category)
        vm.bumpStat(ID, "stat.int." + r.intensity)
        vm.pluginUsed(ID)
    }
}

// ====================================================================== Сводка истории

@Serializable
data class StorySummary(
    val text: String = "",
    val updated: Long = 0L,
    /** наибольший номер сообщения, учтённый в сводке */
    val coveredNum: Int = 0,
    /** наибольший номер на момент последней автоматической попытки (чтобы сбой не вызывал повторы запросов) */
    val triedNum: Int = 0,
    val edited: Boolean = false,
    val gens: Int = 0,
)

class SumSection(val heading: String, val lines: List<String>)

data class StoryCfg(
    val auto: Boolean, val interval: Int, val prompt: String, val format: String,
    val inject: Boolean, val window: Int, val sections: List<Int>,
)

object StoryState {
    /** id чата, для которого сейчас идёт генерация сводки (одна за раз) */
    var busy by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
}

object StoryLogic {
    /** Канонические заголовки (их модель пишет по-английски) и русские ключи локализации. */
    val SECTIONS = listOf(
        "Current situation" to "Текущая ситуация", "Characters present" to "Присутствующие персонажи",
        "Important events" to "Важные события", "Character relationships" to "Отношения персонажей",
        "Active conflicts" to "Активные конфликты", "Important objects" to "Важные предметы",
        "Unresolved events" to "Нерешённые события", "Current location" to "Текущее место", "Current time" to "Текущее время",
    )
    const val FORMAT_STRUCT = "Структурированная"
    const val FORMAT_COMPACT = "Краткая"
    const val DEF_PROMPT = "You maintain a factual summary of an ongoing roleplay between {{user}} and {{char}}. " +
        "Summarize only what has actually happened in the conversation, neutrally and precisely, as a reference for continuing the story."

    fun titleKey(heading: String): String? = SECTIONS.firstOrNull { it.first.equals(heading.trim(), true) }?.second

    fun systemPrompt(cfg: StoryCfg, charName: String, userName: String, update: Boolean): String {
        val heads = cfg.sections.filter { it in SECTIONS.indices }.map { "## " + SECTIONS[it].first }
        val fmt = if (cfg.format == FORMAT_COMPACT) "Under each heading write one short sentence or two (no lists)."
        else "Under each heading write short bullet points starting with \"- \"."
        return (cfg.prompt.ifBlank { DEF_PROMPT }.replace("{{char}}", charName).replace("{{user}}", userName) + "\n\n" +
            "Write the summary using exactly these headings, in this order, in English:\n" + heads.joinToString("\n") + "\n\n" +
            "Rules:\n" +
            "- Use only information explicitly present in the conversation" + (if (update) " and in the previous summary" else "") + ". Never invent events, facts, motives, names or relationships.\n" +
            "- Start a line with (?) when its content is only implied, partly stated or uncertain. Everything without (?) must be directly established.\n" +
            "- If a section has no information, write \"Unknown\".\n" +
            (if (update) "- Merge the new messages into the previous summary: keep what is still true, update what changed, drop what is resolved.\n" else "") +
            "- $fmt\n" +
            "- Write the content of the sections in the language of the conversation. Output nothing outside the sections.")
    }

    /** null = нечего суммировать (нет текста или нет новых сообщений для обновления). */
    fun build(cfg: StoryCfg, charName: String, userName: String, messages: List<Message>, prev: StorySummary?): List<Msg>? {
        val hasPrev = prev != null && prev.text.isNotBlank()
        val usable = messages.filter { it.text.isNotBlank() }
        val src = (if (hasPrev) usable.filter { it.num > prev!!.coveredNum } else usable).takeLast(cfg.window)
        if (src.isEmpty()) return null
        val lines = src.map { m -> "[#" + m.num + "] " + (if (m.role == "user") userName else charName) + ": " + m.text.trim() }
        // из-за лимита берём самые свежие сообщения целиком
        var total = 0
        val kept = ArrayList<String>()
        for (l in lines.asReversed()) { if (total + l.length > 28000 && kept.isNotEmpty()) break; kept.add(0, l); total += l.length + 1 }
        val user = (if (hasPrev) "Previous summary:\n" + prev!!.text.trim() + "\n\nNew messages:\n" else "Conversation:\n") + kept.joinToString("\n")
        return listOf(Msg("system", systemPrompt(cfg, charName, userName, hasPrev)), Msg("user", user))
    }

    fun clean(raw: String): String = raw.trim().removePrefix("```markdown").removePrefix("```md").removePrefix("```").removeSuffix("```").trim()

    fun parse(text: String): List<SumSection> {
        val out = ArrayList<SumSection>()
        var head = ""
        var cur = ArrayList<String>()
        fun flush() { if (head.isNotBlank() || cur.any { it.isNotBlank() }) out.add(SumSection(head, cur.toList())); cur = ArrayList() }
        for (line in text.lines()) {
            val t = line.trim()
            if (t.startsWith("#")) { flush(); head = t.trimStart('#').trim().trimEnd(':').trim('*', ' ') }
            else if (t.isNotEmpty()) cur.add(t)
        }
        flush()
        return out
    }

    fun uncertain(line: String) = line.trimStart('-', '*', ' ').trimStart().startsWith("(?)")
}

object StoryPlugin {
    const val ID = "builtin.story-summary"

    val manifest = PluginManifest(
        id = ID, name = "Сводка истории", version = "1.0.0", author = "GlassTavern",
        description = "Структурированная сводка текущей истории: ситуация, персонажи, события, конфликты, предметы, место и время. Не выдумывает: неточное помечено (?).",
        settings = listOf(
            PluginSettingDef("auto", "Создавать сводку автоматически", "toggle", "false"),
            PluginSettingDef("interval", "Интервал: новых сообщений для автосводки", "number", "20"),
            PluginSettingDef("window", "Сколько последних сообщений учитывать", "number", "60"),
            PluginSettingDef("format", "Формат сводки", "choice", StoryLogic.FORMAT_STRUCT, listOf(StoryLogic.FORMAT_STRUCT, StoryLogic.FORMAT_COMPACT)),
            PluginSettingDef("prompt", "Свой промпт сводки", "text", ""),
            PluginSettingDef("inject", "Добавлять сводку в контекст ИИ", "toggle", "false"),
        ) + StoryLogic.SECTIONS.mapIndexed { i, s -> PluginSettingDef("sec" + (i + 1), "Раздел: " + s.second, "toggle", "true") },
    )

    fun cfg(vm: VM): StoryCfg {
        fun s(k: String) = vm.pluginSetting(manifest, k)
        val secs = StoryLogic.SECTIONS.indices.filter { s("sec" + (it + 1)) != "false" }
        return StoryCfg(
            auto = s("auto") == "true", interval = s("interval").toIntOrNull()?.coerceIn(5, 500) ?: 20,
            prompt = s("prompt"), format = s("format").let { if (it == StoryLogic.FORMAT_COMPACT) it else StoryLogic.FORMAT_STRUCT },
            inject = s("inject") == "true", window = s("window").toIntOrNull()?.coerceIn(10, 300) ?: 60,
            sections = if (secs.isEmpty()) StoryLogic.SECTIONS.indices.toList() else secs,
        )
    }

    /** Необязательная вставка сводки в контекст (только по включённой настройке). */
    fun ctxInject(vm: VM, c: Chat, upTo: Int): List<CtxInject> = PluginHooks.safe(ID, emptyList()) {
        if (!vm.pluginEnabled(ID) || !cfg(vm).inject || c.summary.text.isBlank()) emptyList()
        else listOf(CtxInject(raw(tr("Плагин") + ": " + tr(manifest.name)),
            "Story summary so far (reference only, items marked (?) are uncertain; do not repeat it):\n" + c.summary.text.trim(),
            depth = upTo.coerceIn(0, 10)))
    }

    /** Автосводка после ответа ИИ: только по включённой настройке, не чаще одного запроса на interval новых сообщений, сбой не повторяется. */
    fun maybeAuto(vm: VM, chatId: String) { PluginHooks.safe(ID, Unit) {
        if (!vm.pluginEnabled(ID)) return@safe
        val cfg = cfg(vm)
        if (!cfg.auto || StoryState.busy != null || vm.generating || vm.impBusy) return@safe
        val c = vm.chat(chatId) ?: return@safe
        val base = maxOf(c.summary.coveredNum, c.summary.triedNum)
        if (c.messages.count { it.num > base && it.text.isNotBlank() } < cfg.interval) return@safe
        vm.summarize(chatId, "update", auto = true)
    } }
}

/** Генерация сводки отдельным запросом (не мешает чату). mode: update (дополнить) | regen (с нуля). */
fun VM.summarize(chatId: String, mode: String, auto: Boolean = false) {
    if (!pluginEnabled(StoryPlugin.ID) || StoryState.busy != null || generating) return
    val c = chat(chatId)?.takeIf { !it.locked } ?: return
    val ch = character(c.characterId) ?: return
    val cfg = StoryPlugin.cfg(this)
    val prov = providerFor(c, ch)
    val base = Gen.resolve(presetFor(ch), prov, ch, c)
    val eff = base.copy(temperature = minOf(base.temperature, 0.3), maxTokens = 1500, stream = true)
    val upper = c.messages.maxOfOrNull { it.num } ?: 0
    val msgs = StoryLogic.build(cfg, ch.name, personaFor(c).name, c.messages, if (mode == "update") c.summary else null)
    if (msgs == null) { if (!auto) StoryState.error = "Нет новых сообщений для сводки"; return }
    StoryState.busy = chatId
    StoryState.error = null
    if (auto) chatSettings(chatId) { it.copy(summary = it.summary.copy(triedNum = upper)) }
    scope.launch {
        val sb = StringBuilder()
        var failure: Throwable? = null
        try {
            Net.chat(prov, eff, msgs) { null }.collect { sb.append(it) }
        } catch (e: CancellationException) {
            StoryState.busy = null
            throw e
        } catch (e: Throwable) { failure = e }
        val text = StoryLogic.clean(sb.toString())
        if (failure != null || text.isBlank()) {
            val e = failure ?: IllegalStateException("empty summary response")
            PluginHealth.report(StoryPlugin.ID, e)
            if (!auto) StoryState.error = PluginHealth.sanitize(e.message ?: e.javaClass.simpleName)
        } else {
            val now = System.currentTimeMillis()
            chatSettings(chatId) { cc ->
                cc.copy(summary = cc.summary.copy(text = text, updated = now, coveredNum = upper, triedNum = maxOf(cc.summary.triedNum, upper), edited = false, gens = cc.summary.gens + 1))
            }
            bumpStat(StoryPlugin.ID, "stat.generated")
            if (auto) bumpStat(StoryPlugin.ID, "stat.auto")
            pluginUsed(StoryPlugin.ID)
        }
        StoryState.busy = null
        if (lockPending) vaultLock()   // блокировка, отложенная до конца сводки
    }
}

// ====================================================================== заметки удалённых персонажей

/** Заметки, привязанные только к удалённым персонажам. Они никому не доступны и не удаляются, пока пользователь не решит их судьбу. */
fun VM.orphanNotes(): List<NoteItem> {
    val alive = data.characters.map { it.id }.toSet()
    return data.notes.filter { n -> n.characterIds.isNotEmpty() && n.characterIds.none { it in alive } }
}

/** Из заметок, у которых остались живые персонажи, убирается только ссылка на удалённых; полностью «осиротевшие» не трогаются. */
fun VM.pruneDeadCharacterRefs() {
    val alive = data.characters.map { it.id }.toSet()
    if (data.notes.none { n -> n.characterIds.any { it !in alive } && n.characterIds.any { it in alive } }) return
    update { d -> d.copy(notes = d.notes.map { n ->
        if (n.characterIds.any { it in alive } && n.characterIds.any { it !in alive }) n.copy(characterIds = n.characterIds.filter { it in alive }) else n
    }) }
}

fun VM.reassignNote(id: String, characterIds: List<String>) = update { d ->
    d.copy(notes = d.notes.map { if (it.id == id) it.copy(characterIds = characterIds, updated = System.currentTimeMillis()) else it })
}

// ====================================================================== статистика монетки (чистая логика)

/** Орёл = действие не удаётся (провал), решка = действие удаётся (успех). */
class CoinStats(val heads: Int, val tails: Int) {
    val total get() = heads + tails
    val failed get() = heads
    val succeeded get() = tails
    val failPct: Double get() = if (total == 0) 0.0 else heads * 100.0 / total
    val okPct: Double get() = if (total == 0) 0.0 else tails * 100.0 / total
}

fun coinStats(vm: VM) = CoinStats(vm.pluginStat(CoinPlugin.ID, "stat.heads"), vm.pluginStat(CoinPlugin.ID, "stat.tails"))

fun pctText(v: Double): String = if (v == Math.rint(v)) v.toLong().toString() + "%" else "%.1f%%".format(Locale.US, v)

/** Человекочитаемая метка вставки под сообщением пользователя (код → текст на текущем языке). */
fun injectLabel(code: String): String {
    val p = code.split(":")
    return when (p.firstOrNull()) {
        "coin" -> tr("Монетка") + ": " + tr(if (p.getOrNull(1) == "heads") "Орёл" else "Решка") + " · " + tr(if (p.getOrNull(1) == "heads") "действие не удаётся" else "действие удаётся")
        "devil" -> tr("Сделка с дьяволом") + ": " + tr(DevilLogic.CAT_NAME[p.getOrNull(1)] ?: "Свои") + " · " + tr(DevilLogic.INT_NAME[p.getOrNull(2)] ?: "умеренная")
        else -> code
    }
}

/** Срок жизни результата монетки / сделки до отправки (чистая логика, проверяется тестами). Просроченное не показывается и не отправляется. */
object PendingRules {
    const val TTL_MS = 30L * 60 * 1000
    fun isFresh(time: Long, now: Long) = now - time in 0..TTL_MS
}
