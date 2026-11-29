package app.glasstavern

/** Английские переводы строк интерфейса части 3 (плагины «Заметки» и «Монетка», ядро плагинов). Пользовательские данные сюда не попадают. */
val EN3: Map<String, String> = hashMapOf(
    // ядро плагинов
    "Плагин" to "Plugin", "Использований" to "Uses", "Последняя ошибка плагина" to "Last plugin error",
    "Сбросить настройки плагина" to "Reset plugin settings", "Сбросить настройки плагина?" to "Reset plugin settings?",
    "Настройки вернутся к значениям по умолчанию. Данные плагина (заметки, история) и статистика сохранятся." to
        "Settings will return to their defaults. Plugin data (notes, history) and statistics are kept.",
    // заметки: манифест
    "Заметки" to "Notes",
    "Свои текстовые заметки по категориям. Выбираешь их перед отправкой, и они уходят в контекст ИИ, а не в текст твоего сообщения." to
        "Your own text notes, organized by category. Pick them before sending: they go into the AI context, not into the text of your message.",
    "Роль вставки в запросе" to "Role of the inserted block", "Заголовок блока заметок" to "Notes block header",
    "Добавлять названия заметок" to "Include note titles",
    // заметки: интерфейс
    "Всего" to "Total", "Управление заметками" to "Manage notes", "Поиск" to "Search", "Все" to "All",
    "Заметок пока нет" to "No notes yet", "Ничего не найдено" to "Nothing found",
    "Заметка — готовый текст (факт, стиль, напоминание), который можно отправить ИИ вместе с сообщением." to
        "A note is ready-made text (a fact, a style, a reminder) that you can send to the AI along with a message.",
    "Создать заметку" to "Create a note", "Удалить заметку?" to "Delete note?", "Заметка будет удалена безвозвратно." to "The note will be deleted permanently.",
    "Для всех персонажей" to "For all characters", "Персонажи" to "Characters", "(удалён)" to "(deleted)",
    "Новая заметка" to "New note", "Редактирование заметки" to "Edit note", "Название (необязательно)" to "Title (optional)",
    "Текст заметки" to "Note text", "Текст заметки не может быть пустым" to "The note text cannot be empty",
    "Категория (необязательно)" to "Category (optional)", "Доступна" to "Available for", "Всем персонажам" to "All characters",
    "Заметки для этого сообщения" to "Notes for this message",
    "Они уйдут ИИ как отдельный блок контекста. Твой текст не меняется." to "They go to the AI as a separate context block. Your text is not changed.",
    "Для этого персонажа заметок нет. Создай новую кнопкой «+» или в менеджере плагинов." to
        "There are no notes for this character. Create one with “+” or in the plugin manager.",
    "Предпросмотр" to "Preview", "Выбрано" to "Selected", "ток." to "tok.", "Снять выбор" to "Clear selection",
    // монетка: манифест
    "Монетка" to "Coin flip",
    "Бросок монетки по твоей команде. Орёл: действие не удаётся, решка: удаётся. ИИ получает пометку [OOC:] отдельно от твоего сообщения." to
        "A coin flip on your command. Heads: the action fails, tails: it succeeds. The AI gets an [OOC:] instruction separately from your message.",
    "Вероятность орла, %" to "Heads probability, %", "Вероятность решки, %" to "Tails probability, %",
    "Описание исхода: орёл" to "Outcome description: heads", "Описание исхода: решка" to "Outcome description: tails",
    "Шаблон OOC: орёл" to "OOC template: heads", "Шаблон OOC: решка" to "OOC template: tails",
    "Анимация броска" to "Flip animation", "Длительность анимации, мс" to "Animation duration, ms",
    "Максимум записей истории" to "Maximum history entries",
    // монетка: ошибки проверки
    "Орёл: введи число от 0 до 100" to "Heads: enter a number from 0 to 100", "Решка: введи число от 0 до 100" to "Tails: enter a number from 0 to 100",
    "Сумма вероятностей должна быть ровно 100%" to "The probabilities must add up to exactly 100%",
    "История: число от 10 до 1000" to "History: a number from 10 to 1000",
    // монетка: интерфейс
    "Орёл" to "Heads", "Решка" to "Tails", "действие не удаётся" to "the action fails", "действие удаётся" to "the action succeeds",
    "Статистика" to "Statistics", "Бросков ещё не было." to "No flips yet.", "Бросков" to "Flips", "использовано в сообщениях" to "used in messages",
    "Настроено" to "Configured", "Сбросить статистику" to "Reset statistics", "Вероятности" to "Probabilities",
    "Орёл, %" to "Heads, %", "Решка, %" to "Tails, %",
    "Орёл: действие не удаётся. Решка: действие удаётся. Сумма должна быть 100%." to "Heads: the action fails. Tails: the action succeeds. The total must be 100%.",
    "Исходы и инструкции для ИИ" to "Outcomes and AI instructions",
    "В шаблонах работают {{result}} (HEADS/TAILS), {{outcome}} (описание исхода), {{user}} и {{char}}. Пустое поле = значение по умолчанию. Если в шаблоне нет метки [OOC:], она добавится сама." to
        "Templates support {{result}} (HEADS/TAILS), {{outcome}} (the outcome description), {{user}} and {{char}}. An empty field means the default. If a template has no [OOC:] marker, it is added automatically.",
    "Максимум записей истории (10–1000)" to "Maximum history entries (10–1000)", "Анимация" to "Animation", "Длительность" to "Duration", "мс" to "ms",
    "История" to "History", "История пуста. Брось монетку в чате: кнопка монетки рядом с кнопкой отправки." to "History is empty. Flip a coin in a chat: the coin button next to the send button.",
    "отправлено" to "sent", "Показать ещё" to "Show more", "Очистить историю" to "Clear history", "Очистить историю?" to "Clear history?",
    "Все записи о бросках будут удалены. Статистика и настройки останутся." to "All flip records will be deleted. Statistics and settings are kept.",
    "Сбросить статистику?" to "Reset statistics?", "Счётчики бросков обнулятся. История и настройки останутся." to "Flip counters will be zeroed. History and settings are kept.",
    "Не удалось бросить монетку" to "Could not flip the coin", "Что получит ИИ" to "What the AI will receive",
    "Будет добавлено к следующему отправленному сообщению. Твой текст не меняется." to "It will be added to the next message you send. Your text is not changed.",
    "Напиши действие в поле ввода, брось монетку и отправь сообщение сам." to "Type an action in the input field, flip the coin and send the message yourself.",
    "Бросить ещё раз" to "Flip again", "Бросить монетку" to "Flip the coin", "Убрать результат" to "Discard result",
    // чат
    "Плагины «Заметки» и «Монетка» выключены. Включи их на вкладке «Плагины»." to "The Notes and Coin flip plugins are turned off. Enable them on the Plugins tab.",
)
