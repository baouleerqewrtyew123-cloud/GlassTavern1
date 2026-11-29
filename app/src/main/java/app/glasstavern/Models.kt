package app.glasstavern

import kotlinx.serialization.Serializable
import java.util.UUID

fun uid(): String = UUID.randomUUID().toString()

/** Любой OpenAI-совместимый эндпоинт: OpenAI, OpenRouter, Groq, Ollama, LM Studio, DeepSeek, Mistral, Together, свой прокси... */
@Serializable
data class Provider(
    val id: String = uid(),
    val name: String = "Новый провайдер",
    val baseUrl: String = "https://api.openai.com/v1",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
    /** доп. заголовки, по одному в строке: Имя: значение */
    val extraHeaders: String = "",
    /** путь чата, по умолчанию /chat/completions */
    val chatPath: String = "/chat/completions",
    /** модель понимает картинки (мультимодальный формат image_url) */
    val vision: Boolean = true,
    /** openai | openrouter | anthropic | openclaw | custom; "openai" определяет openrouter/anthropic по адресу */
    val kind: String = "openai",
    /** параметры по умолчанию для этого провайдера (перекрывают пресет, уступают персонажу и чату) */
    val gen: GenOverrides = GenOverrides(),
    /** max_tokens | max_completion_tokens | auto */
    val tokensParam: String = "auto",
    val sendTopP: Boolean = true,
    val sendPenalties: Boolean = true,
    /** JSON-объект: добавляется в тело запроса; значение null удаляет ключ */
    val extraBody: String = "",
)

/** Необязательные переопределения параметров генерации. null = наследовать. Порядок: пресет → провайдер → персонаж → чат. */
@Serializable
data class GenOverrides(
    val temperature: Double? = null,
    val topP: Double? = null,
    val maxTokens: Int? = null,
    val contextTokens: Int? = null,
    val stream: Boolean? = null,
)

/** Заметка автора (как в SillyTavern). position: 0 = перед историей, 1 = в чате на глубине depth от конца. */
@Serializable
data class AuthorNote(
    val enabled: Boolean = false,
    val text: String = "",
    val position: Int = 1,
    val depth: Int = 4,
    /** вставлять, когда число сообщений пользователя кратно frequency (1 = всегда) */
    val frequency: Int = 1,
    val role: String = "system",
)

@Serializable
data class ImpersonationCfg(
    val enabled: Boolean = false,
    val prompt: String = DEFAULT_IMPERSONATION,
)

const val DEFAULT_IMPERSONATION =
    "Write the next message from {{user}}'s perspective, in {{user}}'s voice, based on {{user}}'s persona and the conversation so far. " +
        "Write only {{user}}'s message. Do not write as {{char}} and do not continue {{char}}'s reply. Use the language of the conversation."

@Serializable
data class LoreEntry(
    val id: String = uid(),
    val keys: String = "",          // через запятую
    val content: String = "",
    val enabled: Boolean = true,
    val constant: Boolean = false,   // всегда в промпте
    val depth: Int = 4,              // не используется для позиции, оставлено для совместимости
    val order: Int = 100,
)

@Serializable
data class Lorebook(
    val id: String = uid(),
    val name: String = "Лорбук",
    val entries: List<LoreEntry> = emptyList(),
    val scanDepth: Int = 4,
    val tokenBudget: Int = 1200,
)

@Serializable
data class Persona(
    val id: String = uid(),
    val name: String = "Я",
    val description: String = "",
    val avatar: String = "",   // имя файла в filesDir/avatars
    val personality: String = "",
    val background: String = "",
    val instructions: String = "",
    /** шифрование персоны: в памяти и на диске остаётся заглушка, вся карточка лежит в [sealed] */
    val locked: Boolean = false,
    val sealed: String = "",
)

/** Имя персоны для списков: у зашифрованной персоны с скрытым именем — замочек. */
fun Persona.shown(): String = if (locked && name.isBlank()) "🔒" else name

@Serializable
data class Character(
    val id: String = uid(),
    val name: String = "Новый персонаж",
    val avatar: String = "",
    val description: String = "",
    val personality: String = "",
    val scenario: String = "",
    val firstMes: String = "",
    val altGreetings: List<String> = emptyList(),
    val mesExample: String = "",
    val systemPrompt: String = "",       // перекрывает блок main, если непустой
    val postHistory: String = "",
    val creatorNotes: String = "",
    val tags: String = "",
    val lorebookId: String = "",
    val presetId: String = "",           // пусто = общий пресет
    val providerId: String = "",         // пусто = общий провайдер
    val background: String = "",
    val instructions: String = "",       // инструкции именно для этого персонажа
    val gen: GenOverrides = GenOverrides(),
    val note: AuthorNote = AuthorNote(),
)

enum class BlockKind { MAIN, CHAR_DESC, CHAR_PERSONALITY, SCENARIO, PERSONA, EXAMPLES, LORE, HISTORY, POST, CUSTOM, CHAR_BACKGROUND, CHAR_INSTR, PERSONA_INSTR }

/** Блок промпта, как в SillyTavern Prompt Manager. Порядок = порядок в списке. */
@Serializable
data class PromptBlock(
    val id: String = uid(),
    val name: String = "Блок",
    val kind: BlockKind = BlockKind.CUSTOM,
    val role: String = "system",   // system | user | assistant
    val content: String = "",
    val enabled: Boolean = true,
    /** -1 = по умолчанию для типа. При нехватке контекста блоки с меньшим приоритетом исключаются первыми; порядок отправки задаёт только позиция в списке. */
    val priority: Int = -1,
)

fun defaultPriority(k: BlockKind): Int = when (k) {
    BlockKind.MAIN, BlockKind.HISTORY -> 100
    BlockKind.CHAR_INSTR -> 95
    BlockKind.CHAR_DESC -> 90
    BlockKind.CHAR_PERSONALITY, BlockKind.PERSONA -> 85
    BlockKind.SCENARIO, BlockKind.PERSONA_INSTR -> 80
    BlockKind.CHAR_BACKGROUND -> 75
    BlockKind.POST -> 70
    BlockKind.LORE -> 60
    BlockKind.CUSTOM -> 50
    BlockKind.EXAMPLES -> 40
}

fun PromptBlock.prio(): Int = if (priority >= 0) priority else defaultPriority(kind)

@Serializable
data class Preset(
    val id: String = uid(),
    val name: String = "По умолчанию",
    val temperature: Double = 0.9,
    val topP: Double = 1.0,
    val maxTokens: Int = 800,
    val contextChars: Int = 24000,   // устарело: используется, пока contextTokens = 0
    val contextTokens: Int = 0,      // лимит контекста в оценочных токенах; 0 = contextChars / 4
    val frequencyPenalty: Double = 0.0,
    val presencePenalty: Double = 0.0,
    val stream: Boolean = true,
    val blocks: List<PromptBlock> = defaultBlocks(),
)

/** Названия встроенных блоков (русский текст = ключ локализации). Имена переводятся один раз при создании, дальше это данные пользователя. */
val BLOCK_NAMES: Map<BlockKind, String> = mapOf(
    BlockKind.MAIN to "Основной промпт", BlockKind.CHAR_INSTR to "Инструкции персонажа",
    BlockKind.CHAR_DESC to "Описание персонажа", BlockKind.CHAR_PERSONALITY to "Характер",
    BlockKind.CHAR_BACKGROUND to "Предыстория персонажа", BlockKind.SCENARIO to "Сценарий",
    BlockKind.PERSONA to "Персона пользователя", BlockKind.PERSONA_INSTR to "Инструкции персоны",
    BlockKind.LORE to "Лорбук", BlockKind.EXAMPLES to "Примеры диалога",
    BlockKind.HISTORY to "История чата", BlockKind.POST to "После истории (jailbreak)",
)

fun newBlock(k: BlockKind) = PromptBlock(
    name = tr(BLOCK_NAMES[k] ?: "Блок"), kind = k,
    content = if (k == BlockKind.MAIN) "Ты — {{char}}. Веди ролевую игру с {{user}}. Пиши живо, оставайся в образе, не говори за {{user}}." else "",
)

fun defaultBlocks() = listOf(
    BlockKind.MAIN, BlockKind.CHAR_INSTR, BlockKind.CHAR_DESC, BlockKind.CHAR_PERSONALITY, BlockKind.CHAR_BACKGROUND,
    BlockKind.SCENARIO, BlockKind.PERSONA, BlockKind.PERSONA_INSTR, BlockKind.LORE, BlockKind.EXAMPLES,
    BlockKind.HISTORY, BlockKind.POST,
).map { newBlock(it) }

/** kind: "image" (file = имя файла в хранилище) или "file" (text = содержимое текстового файла) */
@Serializable
data class Attachment(
    val id: String = uid(),
    val kind: String,
    val name: String,
    val file: String = "",
    val text: String = "",
)

@Serializable
data class Message(
    val id: String = uid(),
    val role: String,                    // user | assistant
    val swipes: List<String>,
    val swipe: Int = 0,
    val attachments: List<Attachment> = emptyList(),
    val emotions: List<String> = emptyList(),   // эмоция на каждый свайп (по индексу)
    val time: Long = System.currentTimeMillis(),
    /** вставки плагинов для этого сообщения (заметки, OOC монетки): уходят модели, но не являются частью текста */
    val inject: List<MsgInject> = emptyList(),
    /** сквозной номер в чате (часть 4): живёт в метаданных, текст сообщения не меняется; свайпы номер не меняют */
    val num: Int = 0,
) {
    val text: String get() = swipes.getOrElse(swipe) { "" }
    val emotion: String get() = emotions.getOrElse(swipe) { "" }
}

@Serializable
data class Chat(
    val id: String = uid(),
    val characterId: String,
    val personaId: String = "",
    val title: String = "Чат",
    val messages: List<Message> = emptyList(),
    val updated: Long = System.currentTimeMillis(),
    /** ветка: id чата-родителя и число сообщений, скопированных из него */
    val parentId: String = "",
    val branchFrom: Int = -1,
    // --- часть 2: настройки конкретного разговора
    val providerId: String = "",         // пусто = как у персонажа / общий
    val model: String = "",              // пусто = модель провайдера
    val gen: GenOverrides = GenOverrides(),
    val note: AuthorNote = AuthorNote(),
    // --- часть 4
    val created: Long = 0L,                 // 0 = неизвестно (старые чаты): берётся время первого сообщения
    val nextNum: Int = 1,                   // следующий номер сообщения; только растёт, номера не переиспользуются
    val summary: StorySummary = StorySummary(),   // плагин «Сводка истории»
    // --- версия 1.5.0: шифрование чатов
    /** true = это заглушка зашифрованного чата: содержимое лежит в [sealed] и в памяти недоступно, пока хранилище не разблокировано */
    val locked: Boolean = false,
    val sealed: String = "",
)

@Serializable
data class Look(
    val dark: Boolean = true,
    val style: String = "minimal",       // "minimal" | "glass"
    val accent: Long = 0xFF7A8CFF,
    val accent2: Long = 0xFFD07AFF,
    val autoGradient: Boolean = true,    // цвета из аватарки персонажа
    val bgMode: Int = 0,                 // 0 градиент, 1 однотонный, 2 обои
    val solidBg: Long = 0,               // 0 = по умолчанию для темы
    val glassAlpha: Float = 0.16f,       // прозрачность стекла / плотность панелей
    val glassBorder: Float = 0.45f,      // яркость блика по краю
    val corner: Int = 18,                // скругление панелей, dp
    val bgBlur: Int = 24,                // размытие обоев, dp (API 31+)
    val wallpaper: String = "",          // файл обоев
    val bgDim: Float = 0.25f,
    val fontScale: Float = 1.0f,
    val bubbleUserAlpha: Float = 0.30f,
    val bubbleBotAlpha: Float = 0.14f,
    val bubbleCorner: Int = 18,
    val bubbleTail: Boolean = true,      // «хвостик» у пузыря
    val msgFont: Int = 16,               // размер текста сообщений, sp
    val fontFamily: Int = 0,             // 0 sans, 1 serif, 2 mono, 3 свой импортированный шрифт ([fontId])
    val fontId: String = "",            // id импортированного шрифта (AppData.fonts), используется при fontFamily = 3
    val chatWidth: Int = 340,            // макс. ширина пузыря, dp
    val gap: Int = 10,                   // расстояние между сообщениями, dp
    val showAvatars: Boolean = true,
    val avatarShape: Int = 0,            // 0 круг, 1 скруглённый, 2 квадрат
    val avatarSize: Int = 34,
    val showTime: Boolean = false,
    val animatedBg: Boolean = true,
    val barCompact: Boolean = true,      // маленькая нижняя панель
    val barLabels: Boolean = false,      // подписи на панели
    val showEmotions: Boolean = false,   // показывать эмоции бота
    val emotionMode: Int = 0,            // 0 по тексту (локально), 1 тег от модели
    // --- часть 1: док, анимации, язык, секретная тема
    val dockScale: Float = 1f,           // размер дока
    val dockAlpha: Float = 0.2f,         // прозрачность дока (независима от остальных панелей)
    val dockPos: Int = 0,                // 0 снизу, 1 сверху
    val dockIndicator: Int = 0,          // 0 капсула, 1 линия
    val animSpeed: Float = 1f,           // множитель скорости анимаций дока и сообщений
    val msgAnim: Boolean = true,         // анимация появления/отправки сообщений
    val streamFollow: Boolean = true,    // во время стриминга чат сам прокручивается за новым текстом (выкл = камера стоит на месте)
    val lang: String = "auto",           // auto | ru | en
    val sheetAlpha: Float = 0.85f,       // непрозрачность меню, листов и диалогов (1 = глухая подложка)
    val sheetAccent: Boolean = false,    // подложка меню в цвет акцента
    val sheetColor: Long = 0,            // свой цвет плашек меню/листов/диалогов; 0 = по умолчанию для темы
    val sheetBg: String = "",            // своя картинка на фон плашек (файл в avatars/); пусто = без картинки
    val sheetBgDim: Float = 0.35f,       // затемнение картинки плашки, чтобы текст читался
    val scrollBar: Boolean = true,       // индикатор глубины прокрутки у правого края чата (его можно тянуть)
    val scrollBarHide: Boolean = true,   // прятать индикатор, когда чат не прокручивается
    val scrollBarWidth: Int = 4,         // толщина, dp
    val scrollBarAlpha: Float = 0.6f,    // непрозрачность
    val scrollBarColor: Long = 0,        // свой цвет; 0 = цвет акцента
    val arch: Boolean = false,           // секретная тема Arch Linux (накладывается поверх, настройки не затираются; открывается в «Встроенных темах»)
)

@Serializable
data class AppData(
    val providers: List<Provider> = listOf(Provider()),
    val activeProvider: String = "",
    val characters: List<Character> = emptyList(),
    val personas: List<Persona> = listOf(Persona()),
    val activePersona: String = "",
    val presets: List<Preset> = listOf(Preset()),
    val activePreset: String = "",
    val lorebooks: List<Lorebook> = emptyList(),
    val chats: List<Chat> = emptyList(),
    val look: Look = Look(),
    /** состояние плагинов по id: включён ли и значения настроек */
    val plugins: Map<String, PluginState> = emptyMap(),
    /** манифесты сторонних плагинов, добавленных пользователем */
    val externalPlugins: List<PluginManifest> = emptyList(),
    // --- часть 2
    val note: AuthorNote = AuthorNote(),          // общая заметка автора
    val imp: ImpersonationCfg = ImpersonationCfg(),
    // --- часть 3
    val notes: List<NoteItem> = emptyList(),          // плагин «Заметки»
    val coinHistory: List<CoinResult> = emptyList(),  // плагин «Монетка»
    // --- часть 4
    val devilHistory: List<DevilResult> = emptyList(),      // плагин «Сделка с дьяволом»
    val devilCustom: List<DevilCustom> = emptyList(),       // свои последствия (данные, не настройки: сброс настроек их не трогает)
    val msgMeta: MsgMeta = MsgMeta(),                       // номера и формат времени сообщений
    val activity: Map<String, Map<String, Int>> = emptyMap(), // день (yyyy-MM-dd) → плагин → число активаций
    val vault: VaultCfg = VaultCfg(),              // шифрование чатов (версия 1.5.0)
    val panic: PanicCfg = PanicCfg(),              // секретный код стирания данных (версия 1.7.0); хранится только хэш
    // --- версия 1.9.0
    val userThemes: List<UserTheme> = emptyList(),   // свои темы оформления (Themes.kt); сброс настроек их не трогает
    val fonts: List<FontItem> = emptyList(),         // импортированные шрифты ttf/otf (Fonts.kt), файлы лежат в filesDir/fonts
    val recentColors: List<Long> = emptyList(),      // последние выбранные в палитре цвета (до 12)
    val archUnlocked: Boolean = false,               // секретная тема Arch найдена: карточка появляется среди встроенных тем
    val schema: Int = 2,                          // 3 = миграция части 2, 4 = нумерация сообщений (часть 4)
)
