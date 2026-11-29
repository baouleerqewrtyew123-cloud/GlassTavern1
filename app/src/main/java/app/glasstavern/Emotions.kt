package app.glasstavern

import androidx.compose.ui.graphics.Color

data class Emo(val id: String, val emoji: String, val label: String, val color: Color)

/** Эмоции бота: определение по тексту (локально, без запросов) или по тегу [emotion: x] от модели. */
object Emotions {
    val all = listOf(
        Emo("joy", "😊", "радость", Color(0xFFFFC857)),
        Emo("sadness", "😢", "грусть", Color(0xFF4DA3FF)),
        Emo("anger", "😠", "злость", Color(0xFFFF5B5B)),
        Emo("fear", "😨", "страх", Color(0xFF9B7BFF)),
        Emo("surprise", "😲", "удивление", Color(0xFFFF9F43)),
        Emo("love", "😍", "нежность", Color(0xFFFF6B9A)),
        Emo("embarrassed", "😳", "смущение", Color(0xFFFF8FA3)),
        Emo("thinking", "🤔", "задумчивость", Color(0xFF3AD1C8)),
        Emo("neutral", "😐", "спокойствие", Color(0xFF9AA0B5)),
    )
    private val byId = all.associateBy { it.id }
    fun get(id: String): Emo? = byId[id]

    private val words = mapOf(
        "joy" to listOf("улыб", "смеёт", "смеет", "смех", "рассмея", "хихик", "ухмыл", "радост", "рад ", "весел", "счастлив", "ура", "хаха", "ахах", "smile", "laugh", "grin", "giggle", "happy", "cheer"),
        "sadness" to listOf("груст", "слез", "плач", "рыда", "печал", "всхлип", "тоск", "уныл", "cry", "tear", "sob", "sad", "mourn"),
        "anger" to listOf("злит", "злоб", "ярост", "гнев", "рыч", "бесит", "кричи", "сердит", "хмурит", "angry", "growl", "furious", "snarl", "glare", "scowl"),
        "fear" to listOf("страх", "боит", "боюсь", "дрож", "испуг", "ужас", "паник", "fear", "tremble", "terrif", "afraid", "shiver"),
        "surprise" to listOf("удив", "изумл", "шок", "ахнул", "ошарашен", "округл", "неужели", "gasp", "surpris", "stun", "wide eyes", "shock"),
        "love" to listOf("люблю", "нежно", "обним", "поцел", "целу", "прижим", "ласк", "мурл", "kiss", "hug", "cuddle", "affection", "blush softly"),
        "embarrassed" to listOf("смущ", "покрасн", "румян", "краснеет", "залил", "стесн", "blush", "embarrass", "flustered", "shy"),
        "thinking" to listOf("задум", "размышл", "прищур", "хмурится", "подумал", "ммм", "хм", "ponder", "think", "hmm", "consider"),
    )

    fun detect(text: String): String {
        val t = text.lowercase()
        if (t.isBlank()) return ""
        var best = "neutral"
        var score = 0
        for ((id, ws) in words) {
            var s = 0
            for (w in ws) {
                var i = t.indexOf(w)
                while (i >= 0) { s++; i = t.indexOf(w, i + w.length) }
            }
            if (s > score) { score = s; best = id }
        }
        if (score == 0) {
            if (t.contains('!')) return "surprise"
            if (t.contains('?')) return "thinking"
        }
        return best
    }

    private val tag = Regex("""\s*[\[(]\s*(?:emotion|эмоция)\s*[:=]\s*([A-Za-zА-Яа-я_ ]+?)\s*[\])]\s*$""", RegexOption.IGNORE_CASE)
    private val ru = mapOf(
        "радость" to "joy", "грусть" to "sadness", "злость" to "anger", "страх" to "fear", "удивление" to "surprise",
        "нежность" to "love", "любовь" to "love", "смущение" to "embarrassed", "задумчивость" to "thinking", "спокойствие" to "neutral",
    )

    /** Убирает тег эмоции в конце ответа. Возвращает (чистый текст, id эмоции или ""). */
    fun extract(text: String): Pair<String, String> {
        val m = tag.find(text) ?: return text to ""
        val raw = m.groupValues[1].lowercase().trim()
        val id = if (byId.containsKey(raw)) raw else ru[raw] ?: ""
        return text.substring(0, m.range.first).trimEnd() to id
    }

    const val INSTRUCTION =
        "В самом конце КАЖДОГО ответа, отдельным тегом, укажи текущую эмоцию персонажа в формате [emotion: X], " +
            "где X — одно из: joy, sadness, anger, fear, surprise, love, embarrassed, thinking, neutral. Больше ничего после тега не пиши."
}
