package app.glasstavern

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import java.util.Locale

/**
 * Локализация. Исходные строки в коде — русские (они же служат ключами),
 * английский перевод берётся из [EN]. Язык хранится в snapshot-state, поэтому любой
 * composable, вызвавший [tr], сам перерисуется при смене языка.
 */
object Lang {
    /** "ru" или "en" — уже разрешённый язык. */
    var code by mutableStateOf(resolve("auto"))
        private set

    fun resolve(pref: String): String = when (pref) {
        "ru", "en" -> pref
        else -> if (Locale.getDefault().language in setOf("ru", "uk", "be")) "ru" else "en"
    }

    fun apply(pref: String) { val c = resolve(pref); if (c != code) code = c }
}

private fun hasCyrillic(s: String): Boolean { for (ch in s) if (ch in 'А'..'я' || ch == 'ё' || ch == 'Ё') return true; return false }

private val RULES: List<Pair<Regex, String>> = listOf(
    Regex("^~(\\d+) / (\\d+) ток\\. · история: (\\d+)/(\\d+)$") to "~\$1 / \$2 tok. · history: \$3/\$4",
    Regex("^~(\\d+) / (\\d+) ток\\.$") to "~\$1 / \$2 tok.",
    Regex("^~(\\d+) ток\\.$") to "~\$1 tok.",
    Regex("^В запрос вошло (\\d+) из (\\d+) сообщений\\.$") to "\$1 of \$2 messages are included in the request.",
    Regex("^Старые сообщения \\((\\d+)\\) не отправляются модели из-за лимита контекста, но остаются в чате\\.$") to "Older messages (\$1) are not sent to the model because of the context limit, but they stay in the chat.",
    Regex("(\\d+) симв\\. · (\\d+) слов") to "\$1 chars · \$2 words",
    Regex("(\\d+) сообщ\\.") to "\$1 msgs",
    Regex(" · от сообщения (\\d+)") to " · from message \$1",
    Regex("^Выбрано: (\\d+)$") to "Selected: \$1",
    Regex("^Удалить \\((\\d+)\\)$") to "Delete (\$1)",
    Regex("^Удалить «(.*)»\\?$") to "Delete “\$1”?",
    Regex("^Моделей: (\\d+)$") to "Models: \$1",
    Regex("^Импортирован: (.*)$") to "Imported: \$1",
    Regex("^Плагин добавлен: (.*)$") to "Plugin added: \$1",
    Regex("^Не удалось добавить плагин: (.*)$") to "Could not add plugin: \$1",
    Regex("^Нужно ещё нажатий: (\\d+)$") to "Taps to go: \$1",
    Regex("(\\d+) записей") to "\$1 entries",
    Regex("(\\d+)/(\\d+) блоков · t=(.*) · (\\d+) ток\\.") to "\$1/\$2 blocks · t=\$3 · \$4 tok.",
    Regex("^Лорбук (\\d+)$") to "Lorebook \$1",
    Regex("^Пресет (\\d+)$") to "Preset \$1",
    Regex("^Персона (\\d+)$") to "Persona \$1",
    Regex("^Ветка (\\d+)$") to "Branch \$1",
    Regex("(\\d+) слов") to "\$1 words",
    Regex("(\\d+) симв\\.") to "\$1 chars",
    Regex("^Версия (.*)$") to "Version \$1",
    Regex("^Минимальная длина: (\\d+)$") to "Minimum length: \$1",
    Regex("^Тем импортировано: (\\d+)$") to "Themes imported: \$1",
    Regex("^Будет удалено: (\\d+)$") to "To be deleted: \$1",
)

/** Метка «не переводить»: всё, что пользователь ввёл сам (имена, промпты, заметки), показывается через raw(). */
private const val RAW = '\u2063'
fun raw(s: String): String = RAW + s

fun tr(s: String): String {
    if (s.indexOf(RAW) >= 0) return s.replace(RAW.toString(), "")
    if (Lang.code != "en" || s.isEmpty() || !hasCyrillic(s)) return s
    EN[s]?.let { return it }
    EN2[s]?.let { return it }
    EN3[s]?.let { return it }
    EN4[s]?.let { return it }
    if (s.length > 160) return s
    var r = s
    for ((re, rep) in RULES) if (re.containsMatchIn(r)) r = re.replace(r, rep)
    return r
}

/** Подменяет material3.Text для строк: в пакете приоритет выше, чем у star-импорта. */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
    style: TextStyle = LocalTextStyle.current,
) {
    androidx.compose.material3.Text(
        tr(text), modifier, color, fontSize, fontStyle, fontWeight, fontFamily, letterSpacing, textDecoration,
        textAlign, lineHeight, overflow, softWrap, maxLines, minLines, onTextLayout, style,
    )
}

val EN: Map<String, String> = hashMapOf(
    // навигация / общее
    "Персонажи" to "Characters", "Чаты" to "Chats", "Промпты" to "Prompts", "Плагины" to "Plugins", "Настройки" to "Settings",
    "Отмена" to "Cancel", "Да" to "Yes", "Сохранить" to "Save", "Название" to "Title", "Имя" to "Name", "Нет" to "None",
    "Убрать" to "Remove", "Загрузка…" to "Loading…", "Без имени" to "Unnamed", "Без описания" to "No description",
    "Сохранено" to "Saved", "Общий" to "Default", "Активен" to "Active", "Включено" to "Enabled", "Описание" to "Description",
    // чат
    "Сообщение…" to "Message…", "Чат" to "Chat", "Новый чат" to "New chat", "Картинки" to "Images",
    "Файл (txt, md, json, код…)" to "File (txt, md, json, code…)",
    "В настройках провайдера выключена отправка картинок." to "Image sending is turned off in the provider settings.",
    "Нажимай на сообщения. Долгое нажатие выделяет диапазон до этого сообщения." to "Tap messages to select. Long-press selects a range up to that message.",
    "Не удалось открыть картинку" to "Could not open the image",
    "Поддерживаются только текстовые файлы (txt, md, json, код…)" to "Only text files are supported (txt, md, json, code…)",
    "Удалить сообщения?" to "Delete messages?", "Удалить этот чат?" to "Delete this chat?", "Ветки останутся." to "Branches will be kept.",
    "Его ветки перейдут к родителю." to "Its branches will move to the parent.",
    "Ветка от последнего сообщения" to "Branch from the last message", "Ветки и чаты" to "Branches and chats",
    "Выбрать сообщения" to "Select messages", "Как вариант" to "As a swipe", "Копировать" to "Copy",
    "Название чата" to "Chat title", "Новая ветка отсюда" to "New branch from here",
    "Новый чат с этим персонажем" to "New chat with this character", "Перегенерировать" to "Regenerate",
    "Редактирование" to "Editing", "Редактировать" to "Edit", "Удалить всё до этого (включая)" to "Delete everything up to this (inclusive)",
    "Удалить только это" to "Delete only this", "Удалить это и всё после" to "Delete this and everything after",
    "↺ сбросить" to "↺ reset", "(вложение)" to "(attachment)", "\"речь\"" to "\"speech\"", "**жирный**" to "**bold**",
    "(мысли)" to "(thoughts)", "*действие*" to "*action*",
    // эмоции
    "радость" to "joy", "грусть" to "sadness", "злость" to "anger", "страх" to "fear", "удивление" to "surprise",
    "нежность" to "affection", "смущение" to "embarrassment", "задумчивость" to "thoughtful", "спокойствие" to "calm",
    // редакторы
    "API ключ" to "API key", "Быстрая настройка (любой OpenAI-совместимый API)" to "Quick setup (any OpenAI-compatible API)",
    "Вместе с его чатами." to "Together with its chats.", "Выбери модель" to "Pick a model",
    "Доп. заголовки (Имя: значение, по строке)" to "Extra headers (Name: value, one per line)",
    "Другие приветствия (разделяй строкой ---)" to "Alternate greetings (separate with a --- line)",
    "Заметки автора" to "Creator notes", "Имя подставляется вместо {{user}}. Новые чаты используют активную персону." to "The name replaces {{user}}. New chats use the active persona.",
    "Инструкция после истории" to "Post-history instruction", "Лорбук" to "Lorebook", "Модель понимает картинки (vision)" to "Model understands images (vision)",
    "Модель" to "Model", "Новый провайдер" to "New provider", "Описание (кто ты в этой истории)" to "Description (who you are in this story)",
    "Первое сообщение" to "First message", "Персона" to "Persona", "Персонаж" to "Character",
    "Пресет промпта для этого персонажа" to "Prompt preset for this character", "Примеры диалога" to "Dialogue examples",
    "Провайдер для этого персонажа" to "Provider for this character", "Провайдер" to "Provider", "Путь чата" to "Chat path",
    "Сделать активной" to "Make active", "Сделать активным" to "Make active", "Системный промпт (перекрывает основной)" to "System prompt (overrides main)",
    "Сменить аватар" to "Change avatar", "Список моделей" to "Model list", "Сценарий" to "Scenario", "Теги" to "Tags",
    "Удалить персонажа?" to "Delete character?", "Характер" to "Personality", "Экспорт (V2 JSON)" to "Export (V2 JSON)",
    "Эта персона активна" to "This persona is active", "Новый персонаж" to "New character", "Я" to "Me", "По умолчанию" to "Default", "Блок" to "Block",
    " — лор" to " — lore",
    // списки
    "Импорт карточки (PNG/JSON)" to "Import card (PNG/JSON)", "Не удалось прочитать карточку" to "Could not read the card",
    "Пока пусто. Создай персонажа (+) или импортируй карточку из SillyTavern / chub.ai." to "Nothing here yet. Create a character (+) or import a card from SillyTavern / chub.ai.",
    "Чатов нет. Выбери персонажа на вкладке «Персонажи»." to "No chats yet. Pick a character on the “Characters” tab.",
    // промпты
    "БЛОКИ ПРОМПТА (порядок = порядок отправки)" to "PROMPT BLOCKS (order = sending order)", "Бюджет (токенов)" to "Budget (tokens)",
    "Всегда в промпте" to "Always in prompt", "Глубина сканирования (сообщений)" to "Scan depth (messages)",
    "Добавить запись" to "Add entry", "Добавить свой блок" to "Add custom block", "ЗАПИСИ" to "ENTRIES",
    "Ключевые слова (через запятую)" to "Keywords (comma-separated)", "Контекст (символов)" to "Context (characters)",
    "ЛОРБУКИ" to "LOREBOOKS", "Макс. токенов ответа" to "Max reply tokens", "Название блока" to "Block title",
    "Основной промпт. Если у персонажа задан свой системный промпт, он заменит этот текст." to "Main prompt. If the character has its own system prompt, it replaces this text.",
    "ПАРАМЕТРЫ" to "PARAMETERS", "ПРЕСЕТЫ (БЛОКИ ПРОМПТА)" to "PRESETS (PROMPT BLOCKS)", "Пресет" to "Preset",
    "Произвольный текст. Макросы: {{char}}, {{user}}." to "Free text. Macros: {{char}}, {{user}}.",
    "Промпты и лорбуки" to "Prompts and lorebooks",
    "Пусто = вставляется как есть. Или шаблон с {{value}}, например: [Описание {{char}}: {{value}}]" to "Empty = inserted as is. Or a template with {{value}}, e.g.: [Description of {{char}}: {{value}}]",
    "Сбросить блоки по умолчанию" to "Reset blocks to default", "Свой блок" to "Custom block", "Содержимое" to "Content",
    "Стриминг ответа" to "Stream the reply", "Сюда подставляется история чата. Положение блока = положение истории." to "Chat history goes here. Block position = history position.",
    "Текст / шаблон" to "Text / template", "Удалить блок" to "Delete block", "Удалить запись" to "Delete entry",
    "Основной промпт" to "Main prompt", "Описание персонажа" to "Character description", "Персона пользователя" to "User persona",
    "История чата" to "Chat history", "После истории (jailbreak)" to "Post-history (jailbreak)",
    // сервис
    "Генерация ответа" to "Generating reply", "Ответ готов" to "Reply ready", "Персонаж отвечает…" to "Character is replying…", "Ошибка генерации" to "Generation error",
    // настройки
    "Бэкап" to "Backup", "Внешний вид и стекло" to "Appearance and glass", "Восстановить" to "Restore",
    "Всё хранится только на телефоне. Ключи API лежат в бэкапе открытым текстом: не делись им." to "Everything is stored on the phone only. API keys are in the backup as plain text: don't share it.",
    "ДАННЫЕ" to "DATA", "Импортировано" to "Imported", "Не удалось прочитать файл" to "Could not read the file",
    "ПЕРСОНЫ (КТО ТЫ)" to "PERSONAS (WHO YOU ARE)", "ПРОВАЙДЕРЫ ИИ" to "AI PROVIDERS",
    "ЯЗЫК" to "LANGUAGE", "Авто" to "Auto", "О ПРИЛОЖЕНИИ" to "ABOUT", "Тема Arch Linux включена. Нажми ещё раз 7 раз, чтобы выключить." to "Arch Linux theme is on. Tap 7 more times to turn it off.",
    "I use Arch, btw." to "I use Arch, btw.", "Тема Arch Linux выключена" to "Arch Linux theme is off",
    // внешний вид
    "Внешний вид" to "Appearance", "AMOLED чёрный" to "AMOLED black", "Liquid Glass · светлый" to "Liquid Glass · light",
    "HEX акцента 1" to "Accent 1 HEX", "HEX акцента 2" to "Accent 2 HEX", "HEX фона" to "Background HEX",
    "«Хвостик» у пузыря" to "Bubble tail", "А так мои." to "And this is mine.", "АВАТАРКИ" to "AVATARS",
    "Авто-градиент из аватарки персонажа" to "Auto gradient from the character avatar", "Акцент 1" to "Accent 1", "Акцент 2" to "Accent 2",
    "Анимация градиента" to "Gradient animation", "Без засечек" to "Sans-serif",
    "В чате цвета фона и акценты подбираются по аватарке персонажа и плавно меняются." to "In chat, background and accent colors follow the character avatar and change smoothly.",
    "Выбрать обои" to "Choose wallpaper", "ГОТОВЫЕ ТЕМЫ" to "READY THEMES", "Градиент" to "Gradient",
    "Если включён авто-градиент, в чате он перекрывает эти цвета." to "If auto gradient is on, it overrides these colors in chat.",
    "Закат" to "Sunset", "Затемнение" to "Dimming",
    "К каждому запросу добавляется инструкция, и модель сама пишет тег [emotion: x] в конце ответа. Точнее, но чуть дороже по токенам. Тег скрывается." to "An instruction is added to each request and the model writes an [emotion: x] tag at the end of its reply. More accurate, slightly more tokens. The tag is hidden.",
    "Квадрат" to "Square", "Компактная" to "Floating", "Круг" to "Circle", "Лес" to "Forest",
    "Минимализм · день" to "Minimal · day", "Минимализм · ночь" to "Minimal · night", "Минимализм" to "Minimal",
    "Моноширинный" to "Monospace", "НИЖНЯЯ ПАНЕЛЬ" to "DOCK", "Обои" to "Wallpaper", "Общий масштаб шрифта" to "Global font scale",
    "Однотонный" to "Solid", "ПАНЕЛИ И СТЕКЛО" to "PANELS AND GLASS", "По тексту (локально)" to "From text (local)",
    "Подписи под иконками" to "Labels under icons", "Показывать в чате" to "Show in chat", "Показывать время" to "Show time",
    "Показывать эмоции" to "Show emotions", "Привет! Так выглядят сообщения." to "Hi! This is how messages look.",
    "Прозрачность / плотность" to "Transparency / density", "Пузырь: персонаж" to "Bubble: character", "Пузырь: ты" to "Bubble: you",
    "Размер текста" to "Text size", "Размер" to "Size", "Размытие (Android 12+)" to "Blur (Android 12+)",
    "Расстояние между сообщениями" to "Gap between messages", "С засечками" to "Serif", "СООБЩЕНИЯ" to "MESSAGES", "СТИЛЬ" to "STYLE",
    "Скругление панелей" to "Panel corner radius", "Скругление пузырей" to "Bubble corner radius", "Скруглённый" to "Rounded",
    "ТЕКСТ ИНТЕРФЕЙСА" to "INTERFACE TEXT", "Тег от модели" to "Tag from the model", "Тёмная тема" to "Dark theme",
    "ФОН" to "BACKGROUND", "ЦВЕТА" to "COLORS", "Ширина пузыря" to "Bubble width", "ЭМОЦИИ БОТА" to "BOT EMOTIONS",
    "Эмоция определяется по словам и действиям в *звёздочках*, без лишних запросов. Бейдж над сообщением и цветная рамка аватарки." to "The emotion is detected from words and *asterisk* actions without extra requests. Badge above the message and a colored avatar ring.",
    "Яркость края" to "Edge brightness",
    // новое (часть 1)
    "ТЕМА" to "THEME", "LIQUID GLASS" to "LIQUID GLASS", "Liquid Glass" to "Liquid Glass",
    "Liquid Glass включается только здесь и не зависит от фона." to "Liquid Glass is switched only here and does not depend on the background.",
    "Прозрачность стекла" to "Glass transparency", "Выбрать фон" to "Choose background", "Убрать фон" to "Remove background",
    "Размытие фона" to "Background blur", "Затемнение фона" to "Background dimming",
    "Сначала выбери изображение: размытие и затемнение применяются к нему." to "Pick an image first: blur and dimming apply to it.",
    "Фон не включает Liquid Glass — стиль панелей настраивается отдельно." to "The background does not enable Liquid Glass — panel style is set separately.",
    "Сверху" to "Top", "Снизу" to "Bottom", "На всю ширину" to "Full width", "Положение" to "Position", "Форма" to "Shape",
    "Индикатор" to "Indicator", "Капсула" to "Capsule", "Линия" to "Line", "Размер дока" to "Dock size", "Прозрачность дока" to "Dock transparency",
    "Скорость анимаций" to "Animation speed", "Анимации сообщений" to "Message animations",
    "Язык интерфейса" to "Interface language", "Тема Arch Linux" to "Arch Linux theme", "Выключить тему Arch Linux" to "Turn off Arch Linux theme",
    "Сбросить всё оформление" to "Reset all appearance",
    // плагины
    "Плагин добавлен" to "Plugin added", "Не удалось добавить плагин" to "Could not add plugin",
    "Менеджер плагинов" to "Plugin manager", "Добавить плагин (JSON)" to "Add plugin (JSON)", "ВСТРОЕННЫЕ" to "BUILT-IN", "СТОРОННИЕ" to "THIRD-PARTY",
    "Встроенный" to "Built-in", "Сторонний" to "Third-party", "Версия" to "Version", "Автор" to "Author", "Настройки плагина" to "Plugin settings",
    "У этого плагина нет настроек." to "This plugin has no settings.", "Удалить плагин" to "Remove plugin", "Удалить плагин?" to "Remove plugin?",
    "Плагин будет удалён вместе с его настройками." to "The plugin will be removed together with its settings.",
    "Сторонние плагины пока регистрируются по манифесту (метаданные и настройки). Исполняемый код плагинов появится позже." to "Third-party plugins are currently registered by manifest (metadata and settings). Executable plugin code will come later.",
    "Сторонних плагинов нет. Добавь манифест .json: id, name, version, settings…" to "No third-party plugins. Add a .json manifest: id, name, version, settings…",
    "Включить" to "Enable", "Статистика сообщений" to "Message stats",
    "Показывает под сообщениями число слов и символов." to "Shows the word and character count under messages.",
    "Что показывать" to "What to show", "слова" to "words", "символы" to "characters", "слова и символы" to "words and characters",
    "Только ответы персонажа" to "Character replies only",
    "Файл не является манифестом плагина" to "The file is not a plugin manifest",
    "некорректный id (пример: author.my-plugin)" to "invalid id (example: author.my-plugin)",
    "плагин с таким id уже есть" to "a plugin with this id already exists",
    "нужны name и version" to "name and version are required",
)
