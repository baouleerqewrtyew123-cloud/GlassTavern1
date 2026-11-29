package app.glasstavern

import android.util.Base64
import kotlinx.serialization.json.*

/** Импорт/экспорт карточек формата Tavern Card V1/V2/V3 (PNG с tEXt "chara"/"ccv3" или чистый JSON). */
object Cards {
    class Imported(val character: Character, val lorebook: Lorebook?, val png: ByteArray?)

    private fun pngText(b: ByteArray): Map<String, String> {
        val out = HashMap<String, String>()
        if (b.size < 8 || b[1] != 'P'.code.toByte()) return out
        var p = 8
        while (p + 12 <= b.size) {
            val len = ((b[p].toInt() and 255) shl 24) or ((b[p + 1].toInt() and 255) shl 16) or
                ((b[p + 2].toInt() and 255) shl 8) or (b[p + 3].toInt() and 255)
            val type = String(b, p + 4, 4, Charsets.ISO_8859_1)
            if (len < 0 || p + 8 + len > b.size) break
            if (type == "tEXt") {
                val data = b.copyOfRange(p + 8, p + 8 + len)
                val z = data.indexOf(0.toByte())
                if (z > 0) out[String(data, 0, z, Charsets.ISO_8859_1)] = String(data, z + 1, data.size - z - 1, Charsets.ISO_8859_1)
            }
            if (type == "IEND") break
            p += 12 + len
        }
        return out
    }

    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.contentOrNull.orEmpty()

    fun parse(bytes: ByteArray): Imported? = runCatching {
        val isPng = bytes.size > 8 && bytes[1] == 'P'.code.toByte() && bytes[2] == 'N'.code.toByte()
        val raw = if (isPng) {
            val t = pngText(bytes)
            val b64 = t["ccv3"] ?: t["chara"] ?: return null
            String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
        } else String(bytes, Charsets.UTF_8)
        val root = json.parseToJsonElement(raw).jsonObject
        val d = root["data"]?.jsonObject ?: root

        var book: Lorebook? = null
        d["character_book"]?.takeIf { it is JsonObject }?.jsonObject?.let { cb ->
            val entries = cb["entries"]?.jsonArray?.map { e ->
                val o = e.jsonObject
                LoreEntry(
                    keys = o["keys"]?.jsonArray?.joinToString(", ") { it.jsonPrimitive.content } ?: "",
                    content = o.s("content"),
                    enabled = o["enabled"]?.jsonPrimitive?.booleanOrNull ?: true,
                    constant = o["constant"]?.jsonPrimitive?.booleanOrNull ?: false,
                    order = o["insertion_order"]?.jsonPrimitive?.intOrNull ?: 100,
                )
            } ?: emptyList()
            book = Lorebook(name = cb.s("name").ifBlank { d.s("name") + tr(" — лор") }, entries = entries)
        }
        val extO = d["extensions"]?.takeIf { it is JsonObject }?.jsonObject
        val gt = extO?.get("glasstavern")?.takeIf { it is JsonObject }?.jsonObject
        // depth_prompt — аналог заметки автора персонажа в SillyTavern
        val dp = extO?.get("depth_prompt")?.takeIf { it is JsonObject }?.jsonObject
        val dpText = dp?.s("prompt").orEmpty()
        val ch = Character(
            background = gt?.s("background").orEmpty(),
            instructions = gt?.s("instructions").orEmpty(),
            note = if (dpText.isBlank()) AuthorNote() else AuthorNote(
                enabled = true, text = dpText, position = 1,
                depth = dp?.get("depth")?.jsonPrimitive?.intOrNull ?: 4,
                role = dp?.s("role")?.takeIf { it in setOf("system", "user", "assistant") } ?: "system",
            ),
            name = d.s("name").ifBlank { tr("Без имени") },
            description = d.s("description"),
            personality = d.s("personality"),
            scenario = d.s("scenario"),
            firstMes = d.s("first_mes"),
            mesExample = d.s("mes_example"),
            systemPrompt = d.s("system_prompt"),
            postHistory = d.s("post_history_instructions"),
            creatorNotes = d.s("creator_notes"),
            altGreetings = d["alternate_greetings"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
            tags = d["tags"]?.jsonArray?.joinToString(", ") { it.jsonPrimitive.content } ?: "",
            lorebookId = book?.id ?: "",
        )
        Imported(ch, book, if (isPng) bytes else null)
    }.getOrNull()

    fun exportJson(c: Character, book: Lorebook?): String {
        val o = buildJsonObject {
            put("spec", "chara_card_v2"); put("spec_version", "2.0")
            putJsonObject("data") {
                put("name", c.name); put("description", c.description); put("personality", c.personality)
                put("scenario", c.scenario); put("first_mes", c.firstMes); put("mes_example", c.mesExample)
                put("system_prompt", c.systemPrompt); put("post_history_instructions", c.postHistory)
                put("creator_notes", c.creatorNotes)
                putJsonObject("extensions") {
                    putJsonObject("glasstavern") { put("background", c.background); put("instructions", c.instructions) }
                    if (c.note.text.isNotBlank()) putJsonObject("depth_prompt") {
                        put("prompt", c.note.text); put("depth", c.note.depth); put("role", c.note.role)
                    }
                }
                putJsonArray("alternate_greetings") { c.altGreetings.forEach { add(it) } }
                putJsonArray("tags") { c.tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it) } }
                if (book != null) putJsonObject("character_book") {
                    put("name", book.name)
                    putJsonArray("entries") {
                        book.entries.forEachIndexed { i, e ->
                            addJsonObject {
                                put("id", i)
                                putJsonArray("keys") { e.keys.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it) } }
                                put("content", e.content); put("enabled", e.enabled)
                                put("constant", e.constant); put("insertion_order", e.order)
                            }
                        }
                    }
                }
            }
        }
        return o.toString()
    }
}

/**
 * Импорт чата SillyTavern (файл .jsonl: первая строка — заголовок с user_name / character_name / create_date, дальше по сообщению в строке;
 * также принимается JSON-массив сообщений). Свайпы и выбранный свайп сохраняются, скрытые системные сообщения (is_system) пропускаются.
 * Чистая логика без Android: проверяется юнит-тестами.
 */
object STChat {
    class Parsed(val userName: String, val charName: String, val created: Long, val messages: List<Message>)

    private val FORMATS = listOf(
        "yyyy-MM-dd@HH'h'mm'm'ss's'SSS'ms'", "yyyy-MM-dd@HH'h'mm'm'ss's'", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm:ss",
        "MMMM d, yyyy h:mma", "MMMM d, yyyy h:mm a", "MMM d, yyyy h:mma",
    )

    private fun JsonObject.s(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()

    /** Время из send_date / create_date: число (мс или секунды) или одна из дат SillyTavern. null = не разобрать. */
    fun time(e: JsonElement?): Long? {
        val p = e as? JsonPrimitive ?: return null
        val text = p.content.trim()
        if (text.isEmpty() || text == "null") return null
        text.toDoubleOrNull()?.let { v -> return (if (v < 1e11) v * 1000 else v).toLong() }
        for (f in FORMATS) {
            val sdf = java.text.SimpleDateFormat(f, java.util.Locale.ENGLISH).apply { isLenient = false }
            val pos = java.text.ParsePosition(0)
            val d = sdf.parse(text, pos)
            if (d != null && pos.index > 0) return d.time
        }
        return null
    }

    fun parse(bytes: ByteArray): Parsed? = runCatching {
        val text = String(bytes, Charsets.UTF_8).removePrefix("\uFEFF").trim()
        if (text.isEmpty()) return null
        val objs: List<JsonObject> = if (text.startsWith("["))
            json.parseToJsonElement(text).jsonArray.mapNotNull { it as? JsonObject }
        else text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
            .mapNotNull { l -> runCatching { json.parseToJsonElement(l) as? JsonObject }.getOrNull() }.toList()
        if (objs.isEmpty()) return null
        val header = objs.first().takeIf { !it.containsKey("mes") }
        val rows = objs.filter { it.containsKey("mes") && (it["is_system"] as? JsonPrimitive)?.booleanOrNull != true }
        val created = time(header?.get("create_date"))

        val msgs = ArrayList<Message>()
        var prev = created ?: 0L
        for (o in rows) {
            val mes = o.s("mes")
            val list = (o["swipes"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            val swipes = (if (list.isEmpty()) listOf(mes) else list).toMutableList()
            val idx = ((o["swipe_id"] as? JsonPrimitive)?.intOrNull ?: 0).coerceIn(0, swipes.lastIndex)
            if (mes.isNotBlank()) swipes[idx] = mes   // текст, правленный после генерации, главнее
            if (swipes.all { it.isBlank() }) continue
            val t = time(o["send_date"]) ?: (prev + 1000)
            prev = t
            val user = (o["is_user"] as? JsonPrimitive)?.booleanOrNull == true
            msgs.add(Message(role = if (user) "user" else "assistant", swipes = swipes, swipe = idx, time = t))
        }
        if (msgs.isEmpty()) return null
        val userName = header?.s("user_name").orEmpty().ifBlank { rows.firstOrNull { (it["is_user"] as? JsonPrimitive)?.booleanOrNull == true }?.s("name").orEmpty() }
        val charName = header?.s("character_name").orEmpty().ifBlank { rows.firstOrNull { (it["is_user"] as? JsonPrimitive)?.booleanOrNull != true }?.s("name").orEmpty() }
        Parsed(userName, charName, created ?: msgs.first().time, msgs)
    }.getOrNull()
}
