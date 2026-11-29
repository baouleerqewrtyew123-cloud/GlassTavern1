package app.glasstavern

/** Однократная миграция данных до формата части 2 (schema = 3). Пользовательские данные не меняются, кроме названий-«заготовок». */
object Migrate {
    private val SEED = setOf(
        "Я", "По умолчанию", "Новый провайдер", "Новый персонаж", "Лорбук", "Блок", "Свой блок", "Чат",
    ) + BLOCK_NAMES.values
    private val NUMBERED = Regex("^(Персона|Пресет|Лорбук|Ветка) \\d+$")

    /** Заготовка («Новый персонаж», «Пресет 2»…) → название на текущем языке, один раз. После этого имя — обычные данные и не переводится. */
    private fun seed(n: String) = if (n in SEED || NUMBERED.matches(n)) tr(n) else n

    private val ANCHOR = mapOf(
        BlockKind.CHAR_INSTR to BlockKind.MAIN,
        BlockKind.CHAR_BACKGROUND to BlockKind.CHAR_PERSONALITY,
        BlockKind.PERSONA_INSTR to BlockKind.PERSONA,
    )

    /** Часть 4: нумерация сообщений и дата создания чатов. Текст и данные не меняются. */
    private fun v4(d: AppData): AppData = d.copy(
        chats = d.chats.map { c -> Numbering.normalize(c).let { n -> if (n.created > 0) n else n.copy(created = n.messages.firstOrNull()?.time ?: n.updated) } },
        schema = 4,
    )

    fun run(d: AppData): AppData {
        val a = if (d.schema >= 3) d else v3(d)
        return if (a.schema >= 4) a else v4(a)
    }

    private fun v3(d: AppData): AppData {
        val presets = d.presets.map { p ->
            var blocks = p.blocks.map { it.copy(name = seed(it.name)) }
            for ((kind, anchor) in ANCHOR) {
                if (blocks.any { it.kind == kind }) continue
                val at = blocks.indexOfFirst { it.kind == anchor }
                val nb = newBlock(kind)
                blocks = if (at >= 0) blocks.take(at + 1) + nb + blocks.drop(at + 1) else blocks + nb
            }
            p.copy(name = seed(p.name), blocks = blocks)
        }
        return d.copy(
            presets = presets,
            providers = d.providers.map { it.copy(name = seed(it.name)) },
            personas = d.personas.map { it.copy(name = seed(it.name)) },
            characters = d.characters.map { it.copy(name = seed(it.name)) },
            lorebooks = d.lorebooks.map { it.copy(name = seed(it.name)) },
            chats = d.chats.map { it.copy(title = seed(it.title)) },
            schema = 3,
        )
    }
}
