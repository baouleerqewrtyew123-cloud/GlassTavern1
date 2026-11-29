# CLAUDE.md — GlassTavern (читай целиком, это 2 минуты)

## Что это
Android-клиент в стиле SillyTavern (ролевые чаты с LLM) **без сервера**. Один модуль `:app`, пакет `app.glasstavern`, всё лежит плоско в
`app/src/main/java/app/glasstavern/` (~7500 строк, 40 файлов, подпапок нет).
Kotlin 2.0.20 · Jetpack Compose (BOM 2024.09.03) + Material3 · OkHttp 4.12 · kotlinx-serialization · coroutines. minSdk 26, target/compile 35, JVM 17.
Версия сейчас **1.9.0** (versionCode 11). Язык интерфейса и комментариев в коде — **русский**; пиши комментарии и ответы пользователю по-русски.

## Команды
```
gradle :app:testDebugUnitTest        # юнит-тесты логики (Part3Test, Part4Test) — запускай после любой правки логики
gradle :app:assembleDebug --no-daemon # APK → app/build/outputs/apk/debug/
```
Сборка у пользователя (Windows): `.\build.bat` (APK в `dist\`, `build.bat test` — ещё и тесты) или вручную `.\gradlew.bat :app:assembleDebug --console=plain`; `local.properties` с `sdk.dir=` (прямые слэши). `gradlew`/`gradlew.bat` — самодельные загрузчики Gradle 8.9 (jar-обёртки нет). **В `build.bat` не задавай переменные внутри `( )`-блоков:** cmd подставляет `%VAR%` при разборе всего блока (так он раньше и ломался на поиске SDK). Скрипт только ASCII и CRLF.
Gradle wrapper в репозитории нет (CI ставит gradle 8.9 сам, `.github/workflows/build.yml`, на каждый push собирает debug APK).
Без сети (Google/Maven недоступны) сборка не пойдёт — тогда проверяй код вручную и честно скажи, что не собрал.
Тестов UI нет, тестируется только чистая логика (без Android-классов, но `tr()`/`Lang` в тестах работают, т.к. язык по умолчанию «ru»).

## Карта файлов: «где что лежит»
Названия `Part4*`/`PluginKit` исторические (делались по «частям»), **по имени файла содержимое не угадать** — смотри таблицу.

| Что нужно | Файл |
|---|---|
| **Модели данных** (Provider, Character, Persona, Preset, PromptBlock, Message, Chat, Look, AppData, Lorebook, AuthorNote…) | `Models.kt` |
| **Единый стейт и вся бизнес-логика действий** (CRUD, send, generate, regenerate, swipe, branch, impersonate, import/export) | `VM.kt` |
| Хранилище: один `data.json` + `avatars/`, debounce-запись 400 мс | `Store.kt` |
| Шифрование API-ключей на диске ключом Android Keystore (AES-GCM, префикс `enc1:`; привязано к устройству) | `Secure.kt` |
| **Шифрование чатов:** `VaultCfg`, PBKDF2+AES-256-GCM, `Vault.isProtected/stub/unseal/forDisk` (на диск и в бэкап защищённые чаты идут только зашифрованными; в памяти заглушка `Chat.locked=true, sealed=blob`). Логика блокировки — `VM` (раздел «шифрование чатов») | `Vault.kt` |
| Экраны шифрования: `LockScreen`, `UnlockScreen`, `VaultScreen`, `ProtectSwitch`, `ChatProtectBlock` | `VaultUI.kt` |
| **Секретный код стирания** (`PanicCfg`, `Panic`: хэш, проверка, `wipe`) и **сбросы настроек** (`Reset.personal/global`) — чистая логика; действия `panic*`/`reset*` — в `VM`; кнопки — в `Settings.kt` | `Reset.kt` |
| Миграции схемы данных (`AppData.schema`, сейчас 4) | `Migrate.kt` |
| **Сборка промпта** (блоки пресета, заметки, лорбук, бюджет токенов, отчёт `Assembly`) + `Tok.est` + `Gen.resolve` (наложение параметров) | `Prompt.kt` |
| HTTP/SSE-клиент, тело запроса под тип провайдера, ошибки, автоповтор, `/models`, проверка соединения | `Net.kt` |
| Импорт/экспорт карточек Tavern V1/V2/V3 (PNG tEXt `chara`/`ccv3` и JSON); `STChat` — разбор чата SillyTavern (.jsonl), `vm.importChat`, кнопка на вкладке «Чаты» (`Lists.kt`) | `Cards.kt` |
| Эмоции бота (по тексту или тегом от модели) | `Emotions.kt` |
| Foreground-сервис генерации + уведомления | `Service.kt` (манифест: `GenService`, dataSync) |
| **Локализация** (RU→EN) | `Strings.kt` (`Lang`, `tr`, `raw`, подмена `Text`, `RULES`, словарь `EN`), `Strings2/3/4.kt` (`EN2/EN3/EN4`) |
| Навигация и корень UI (`Screen`, `Nav`, `Root`, вкладки) | `MainActivity.kt` |
| Дизайн-система «стекло»: `AppTheme`, `Look`-хелперы, `Glass`, `Backdrop`, `Avatar`, `GButton`, `Field`, `GSlider`, `GSwitch`, `Chip`, `TopBar`, `ConfirmDialog`, `ErrorBanner` | `Glass.kt` |
| Нижний док (5 вкладок), `Look.ms()` — скорость анимаций | `Dock.kt` |
| Палитра/авто-цвета из аватарки | `Colors.kt` |
| Тема Arch (логотип везде: `archLook`, `ArchLogo`, `ArchBackdrop`), `APP_VERSION` | `Arch.kt` |
| **Темы:** встроенные (`Themes.ALL`), свои (`UserTheme`), файл темы JSON, `ArchSecret` (секрет: по 3 нажатия на каждую синюю тему), экран `ThemesScreen` | `Themes.kt` |
| **Палитра цвета:** `ColorChoice` (везде вместо рядов кружков и HEX), `ColorPickerDialog`, `ColorMath` | `ColorPicker.kt` |
| **Обрезка аватарок:** `rememberAvatarPicker` (выбор → кроппер → PNG 512), `AvatarCropper`, `CropMath` | `Cropper.kt` |
| **Свои шрифты** ttf/otf: `Fonts` (файлы в `filesDir/fonts`), `FontRules` | `Fonts.kt` |
| Вкладки: Персонажи, Чаты (+ file pickers `rememberPicker/Exporter`) | `Lists.kt` |
| Вкладка «Промпты» + редакторы пресета и лорбука | `Prompts.kt` |
| Вкладка «Настройки» | `Settings.kt` |
| Редакторы: персонаж, персона, провайдер; `Page`, `ChipRow` | `Editors.kt` |
| Редактор внешнего вида | `LookEditor.kt` |
| Экран чата (`ChatScreen`, пузыри, ввод) | `ChatUI.kt` |
| Диалоги/шиты чата: меню сообщения, редактор, ветки, вложения, просмотр картинки | `ChatParts.kt` |
| Настройки чата, заметка автора, предпросмотр промпта, имперсонация | `AiUi.kt` |
| **Ядро плагинов:** манифест/состояние/`PluginRegistry`, вкладка «Плагины», карточки настроек | `Plugins.kt` |
| Плагин-хуки (`PluginHooks`), `PluginPending`, `MsgInject`/`CtxInject`, плагины **Заметки** и **Монетка** (логика) | `PluginKit.kt` |
| UI Заметок / UI Монетки | `NotesUI.kt` / `CoinUI.kt` |
| Плагины **Сделка с дьяволом** и **Сводка истории** (логика), `PluginHealth` (журнал ошибок), `Numbering` (номера сообщений), `MsgFmt`, `Activity` | `Part4Core.kt` |
| UI части 4: кнопки в поле ввода, листы монетки/сделки, `SummaryScreen`, `PluginStatsScreen`, `MsgInfoScreen` | `Part4UI.kt` |
| Кнопка плагинов в поле ввода, чипы выбранного | `ChatPlugins.kt` |
| Доки плагинов + примеры | `docs/PLUGINS.md`, `docs/examples/` |
| Тесты | `app/src/test/java/app/glasstavern/Part3Test.kt`, `Part4Test.kt` |

## Архитектура в 10 строках
- **`VM` — синглтон на процесс**, живёт в `App` (`(application as App).vm`), в UI доступен через `LocalVM.current`. Это не `androidx.ViewModel`.
- Всё состояние — **один иммутабельный `AppData`** в `var data by mutableStateOf`. Менять **только** через `vm.update { d -> d.copy(...) }` — он обновляет язык и ставит отложенную запись на диск. Прямых мутаций нет.
- Горячее состояние генерации (`genTarget`, `genChat`, `streamText`, `error`, `impText`…) вынесено из `AppData` в отдельные `mutableStateOf` в VM, чтобы токены стрима не перерисовывали весь список. В `data.json` оно не попадает.
- Диск: `filesDir/data.json` (ключи шифруются в `Store.save` через `Secure.seal`, расшифровываются в `load`), `avatars/` (аватары, обои, вложения-картинки), `plugin-errors.json`, при битом файле — копия `data.broken.json` и старт с пустыми данными.
- Бэкап пользователя = `exportJson` (ключи **открытым текстом**), импорт проходит через `Migrate.run`.
- Навигация самодельная: `sealed interface Screen` + `Nav.stack` в `MainActivity.kt`; `Root()` рисует вкладки (индексы 0..4: Персонажи, Чаты, Промпты, Плагины, Настройки) или верхний экран стека.

### Путь «отправить сообщение»
`ChatUI` → `vm.send(chatId, text, attachments)` → `PluginHooks.consume` (забирает выбор плагинов из `PluginPending` → `Message.inject`) → `Numbering.append` → `generate()`:
`vm.assemble()` → `Prompt.assemble(...)` → `List<Msg>` → `Net.chat(...)` (Flow кусков SSE) → копится в `streamText` → `commit()` пишет в `swipes[swipe]`.
Параллельно: `GenService` держит процесс (foreground + wakelock), автоповтор ≤2 раз только для временных ошибок и только пока ничего не пришло, уведомление «Ответ готов», если приложение не на экране. После успеха — `StoryPlugin.maybeAuto`.
**`vm.assemble` — единая точка сборки**: её же используют генерация, имперсонация, предпросмотр (`PromptPreviewScreen`) и отчёт об обрезке. Не собирай промпт в обход неё.

### Промпт (`Prompt.assemble`) — инварианты
- Порядок отправки = порядок `Preset.blocks`; тип блока (`BlockKind`) решает, какой текст подставить; `{{value}}` в блоке — место для данных, `{{char}}/{{user}}/<BOT>/<USER>` — макросы (`Prompt.macros`).
- Приоритет блока (`PromptBlock.prio()`) влияет **только на то, что выкинуть первым** при нехватке контекста; порядок не меняет. `MAIN`/`HISTORY` = 100, не выкидываются.
- **История никогда не удаляется** — в запрос просто не входят старые сообщения (`Assembly.firstIncluded`, пометка в чате).
- Заметки автора (общая → персонажа → чата) и вставки плагинов идут одним путём: дедуп по нормализованному тексту, позиция 0 = перед историей, 1 = на глубине `depth` от конца. Статусы в отчёте: `ok|off|empty|duplicate|trimmed|note-skip`.
- Оценка токенов — грубая (`Tok.est`: ASCII/4 + прочее/2.2), токенизатора нет.
- Параметры генерации накладываются **пресет → провайдер → персонаж → чат** (`Gen.resolve`, `GenOverrides`, `null` = наследовать). Провайдер выбирается чат → персонаж → активный (`vm.providerFor`), пресет — персонаж → активный.

### Сеть (`Net.kt`)
Любой OpenAI-совместимый `/chat/completions`. Тип провайдера `Provider.kind` (`openai|openrouter|anthropic|openclaw|custom`; `"openai"` уточняется по URL в `Providers.kindOf`). Модели «рассуждения» (`o1…`, `gpt-5…`) получают `max_completion_tokens` и без temperature/top_p. `Provider.extraBody` (JSON) перекрывает тело, `null` удаляет ключ. Ошибки → `ApiError(code, msg, retryable)` с локализованным текстом.

## Плагины (самая «хитрая» часть)
- Встроенные (Kotlin, регистрируются в `PluginRegistry.init`): `builtin.notes`, `builtin.coin-flip`, `builtin.devils-deal`, `builtin.story-summary`, `builtin.message-stats`. Внешние — **только JSON-манифест** (метаданные + настройки), **чужой код не исполняется никогда**.
- Все плагины **выключены по умолчанию**; выключенный плагин не выполняется, не влияет на промпт, его кнопка скрыта.
- Состояние: `AppData.plugins[id]` = `PluginState(enabled, values: Map<String,String>, uses)`. Настройки — строки (`toggle|text|number|choice`). Ключи `stat.*` — статистика: **сброс настроек её не трогает**, сброс статистики не трогает настройки/данные.
- Данные плагинов лежат в `AppData` (`notes`, `coinHistory`, `devilHistory`, `devilCustom`, `activity`) и `Chat.summary`.
- **Любой код плагина в точках интеграции оборачивай в `PluginHooks.safe(ID, fallback) { }`** и проверяй `vm.pluginEnabled(ID)` — ошибка уходит в `PluginHealth`, не роняя приложение.
- Как влиять на промпт: плагин **никогда не правит текст пользователя**. Выбор копится в памяти (`PluginPending`, по id чата, TTL 30 мин, не переживает рестарт) → при `send` превращается в `Message.inject` (`MsgInject`) → `PluginHooks.injects` берёт вставки **только из последнего user-сообщения** (поэтому перегенерация вставляет их ровно один раз) → `CtxInject` → `Prompt.assemble(injects=…)`.
- Ничего не отправляется само: бросок монетки/сделка — только по кнопке; пустое сообщение при выбранных плагинах не отправляется.
- **Добавить плагин:** `docs/examples/ExamplePlugin.kt.txt` + `docs/PLUGINS.md`. Шаги: `object XPlugin { ID = "builtin.x" (валидный id: `[a-z0-9]+(\.[a-z0-9_-]+)+`), manifest }` → `registerBuiltIn(manifest)` (+декоратор под сообщением) и `registerPanel(ID, replacesSettings)` в `PluginRegistry.init` → если нужна вставка в контекст — ветка в `PluginHooks.consume` и/или `ctxInject` в `VM.assemble` → кнопка в `ComposerToolButtons`/`ChatPluginSheet` → статистика через `bumpStat`/`pluginUsed` → строки в `EN*` → тест.

## ⚠️ Локализация — главная ловушка
- **Русская строка в коде = ключ перевода.** `Text("Сохранить")` на самом деле вызывает **наш** `Text` из `Strings.kt` (в пакете он приоритетнее star-импорта `material3.*`), который делает `tr(text)`. **Не импортируй `androidx.compose.material3.Text` явно** — потеряешь перевод.
- Новая видимая строка ⇒ добавь пару `"Русский" to "English"` в **любую из карт** `EN/EN2/EN3/EN4` (новые клади в `Strings4.kt`; один ключ — в одной карте). Русский текст в коде и ключ в карте должны совпадать побуквенно: меняя формулировку в UI, меняй и ключ.
- Строки с числами/подстановками: либо regex-правило в `RULES` (`Strings.kt`), либо шаблон `tr("Ветка $n")` с правилом. Строки длиннее 160 символов regex-правилами не обрабатываются.
- **Всё, что ввёл пользователь** (имена, промпты, заметки, названия чатов), показывай через `raw(...)` — иначе оно попытается переводиться. Тексты, идущие модели (OOC-шаблоны, `Reference notes…`), — английские и не локализуются.
- Не-`Text` места (Toast, заголовки каналов, названия в `Migrate`) вызывай через `tr()` вручную.
- Названия-«заготовки» («Новый персонаж», «Пресет 2»…) переводятся **один раз** при создании/миграции и дальше становятся данными пользователя.
- Язык: `Look.lang = auto|ru|en`, `Lang.code` — snapshot-state, смена применяется без перезапуска.

## Данные и миграции
- Новое поле в `@Serializable`-модели → **всегда со значением по умолчанию** (`ignoreUnknownKeys` и `encodeDefaults` включены, старые `data.json` и бэкапы должны читаться).
- Меняется структура/нужно переписать старые данные → увеличь `AppData.schema`, добавь шаг в `Migrate.run` (идемпотентный; пример — `v4`: нумерация сообщений), добавь тест (см. `migrationNumbersChatsOnceAndKeepsText`).
- Номера сообщений: `Message.num` + `Chat.nextNum` **только растут**, не переиспользуются, не меняются при свайпах; создавать сообщения в чате через `Numbering.append`, ветка копирует счётчик.
- R8/proguard: `isMinifyEnabled = true` в release; для новых `@Serializable` классов правил менять не нужно (общие правила в `proguard-rules.pro`). Release подписан debug-ключом намеренно.

## Конвенции UI
- Компоненты берём из `Glass.kt` (`Glass`, `GButton`, `IconBtn`, `Field`, `GSlider`, `GSwitch`, `Chip`, `SectionTitle`, `ConfirmDialog`, `TopBar`, `Page`/`ChipRow` из `Editors.kt`, `Sheet`/`ActionRow` из `ChatParts.kt`). Не рисуй свои карточки/кнопки — стиль («Минимализм» / «Liquid Glass», `Look.style`) и прозрачности должны работать везде.
- Внешний вид читается из `LocalLook.current` (`Look`); цвета текста — `textColor(look)`; скорость анимаций — `look.ms(base)`.
- Мелкие приватные хелперы (`FAINT`, `Hint`, `Semi`) повторяются в каждом файле как `private` — это норма, не выноси без нужды.
- Новый экран: `data class ScXxx(...) : Screen` (или `data object`) + ветка в `when` в `Root()` + `nav.push(ScXxx)`; назад — `nav.pop()` (системная «назад» уже привязана).
- Новая вкладка дока: `Dock.kt` (список `DockItem`) + `when (t)` в `Root()`; миграцию индексов не забудь.
- Тема Arch накладывается поверх `Look` (`archLook`), пользовательские настройки не затирает — не трогай `Look` напрямую ради неё.

## Как делать типовые задачи
| Задача | Куда |
|---|---|
| Новая настройка внешнего вида | поле в `Look` (с default) → контрол в `LookEditor.kt` → использование через `LocalLook` → строки в `EN4` |
| Новый тип блока промпта | `BlockKind` + `BLOCK_NAMES` + `defaultPriority` (`Models.kt`) → ветка в `when` в `Prompt.assemble` → `kindHint` в `Prompts.kt` → если блок должен появиться у старых пользователей — шаг в `Migrate` (как `ANCHOR`) |
| Новое поле персонажа | `Character` → `CharacterEditor` (Editors.kt) → импорт/экспорт в `Cards.kt` (кладём в `extensions.glasstavern`) → при необходимости в `Prompt.assemble` |
| Новый параметр провайдера/запроса | `Provider` → `ProviderEditor` → `Net.body` |
| Новое действие над чатом | функция в `VM` (через `update`/`chatUpdate`) → пункт в `MessageMenu`/`ChatParts.kt` |
| Новый плагин | см. раздел «Плагины» |
| Поднять версию | `app/build.gradle.kts` (`versionCode`, `versionName`), `Arch.kt: APP_VERSION`, секция в `README.md`, заголовок `docs/PLUGINS.md` |

## Правила работы
1. Сначала читай нужный файл целиком (они короткие, 50–700 строк); строки в коде длинные — не режь вывод `cut`-ом при правке.
2. Не меняй поведение «молча»: логика в README (части 1–4) — это спецификация; если правишь поведение плагинов/промпта/нумерации — обнови README/`PLUGINS.md` и тесты.
3. Не ломай обратную совместимость `data.json`. Не вызывай `store.save`/`update` из цикла на каждый токен.
4. Не добавляй зависимости без необходимости (сборка идёт в CI с чистого листа, minSdk 26).
5. Любая работа с `API key` — только через `Provider.apiKey` в памяти; в логи/журнал ошибок ключи не писать (`PluginHealth` их вычищает).
6. После правки логики — `gradle :app:testDebugUnitTest`; если сборка недоступна, скажи об этом явно.
7. Файлы-«мусор» не создавай; новый код клади в подходящий существующий файл по таблице выше, новый файл — только если тема явно новая (и добавь строку в таблицу этого файла).

## Шифрование чатов (1.5.0) — инварианты
- Любой `store.save`/экспорт идёт через `Vault.forDisk(data, key)`; ключ только в памяти `VM.vaultKey`, никогда не на диске.
- Правки заблокированного чата (`Chat.locked`) игнорируются в `chatUpdate/chatSettings/renameChat`; фоновые задачи (сводка) откладывают блокировку (`lockPending`).
- Новый чат защищённого персонажа/персоны при заблокированном хранилище не создаётся (`canCreateChat`).
- Листы/диалоги берут заливку из `panelFill()` (следует `Look.glassAlpha`), не используй глухой `surfaceContainerHigh`.

## Шифрование персон, замок импорта/экспорта, плашки (1.6.0) — инварианты
- Персона: `Persona.locked/sealed`, `Vault.stubPersona/unsealPersona` (aad = `persona:<id>`), `Vault.forDisk` шифрует и персоны. Карточку меняй только через `vm.savePersona` (заблокированную игнорирует); «закрыта» = `vm.personaLocked(p)` (включая старую незашифрованную запись, пока хранилище не разблокировано; при разблокировке `vaultUnlock` перезаписывает диск). В списках имя берётся через `Persona.shown()`.
- Любая новая кнопка импорта/экспорта данных обязана идти через `rememberVaultGate(...)` (VaultUI.kt), а логика в `VM` проверять `dataLocked`.
- Экран ввода пароля: фазы 0 обычная / 1 ошибка / 2 успех в `LockScreen`; применение разблокировки в `vm.vaultUnlock(pw, onVerified, holdMs)` откладывается на время анимации успеха. Обработчики в `pointerInput(Unit)` берём через `rememberUpdatedState`.
- Плашки: `Look.sheetColor/sheetBg/sheetBgDim`, фон рисует `Modifier.sheetSurface()`, тему внутри плашки задаёт `PanelTheme`. Диалоги — только `GAlertDialog` (не `AlertDialog` из material3).
- Код этой версии в среде разработки не компилировался (нет Android SDK/сети): первая сборка — через `build.bat` (или `gradlew.bat :app:assembleDebug`) или CI, смотри ошибки компилятора.

## Секретный код стирания и сбросы (1.7.0) — инварианты
- Код хранится только как хэш (`AppData.panic`, PBKDF2 100 000 итераций); `PanicCfg.len` открыт, по нему `vm.panicMayMatch` отсеивает обычные тексты без хэширования. Хэш всегда считай в фоне (`withContext(Dispatchers.Default)`), `cfg` бери на главном потоке заранее.
- Срабатывает в двух местах: `vm.vaultUnlock` (вместо пароля, для экрана выглядит как успех) и кнопка отправки в `ChatUI` (`vm.panicCheck`, сообщение не отправляется). Новый вход для пароля/сообщений — не забудь `panicCheck`/`Panic.matches`.
- `vm.panicWipe()` → `Panic.wipe` (чаты, персоны, персонажи; остальное не трогать) + `Store.wipeNow` (запись без задержки, потом удаление ВСЕХ файлов из `avatars/`, кроме обоев/плашек/фона экрана пароля — `Panic.keepFiles`). После стирания генерация отменяется, уведомления/сводка для стёртого чата подавляются (`gone` в `generate`).
- Код не может совпадать с паролем шифрования: проверка в `vm.panicSet` и в `PasswordDialog`.
- `Reset.personal` — переопределения чатов/персонажей; `Reset.global` — Look, заметка, имперсонация, `msgMeta`, настройки плагинов (статистика `stat.*` остаётся), параметры запросов провайдеров. Ключи, данные, шифрование и код не сбрасываются. Меняя набор полей-настроек в моделях, обнови эти функции и тесты (`VaultTest`).
- Прокрутка чата: `LazyListState.toBottom` в `ChatUI.kt` (прыжок к последнему + `scrollBy` до конца). Не заменяй на `scrollToItem(last)`: он ставит начало элемента вверху экрана.
- `Look.streamFollow` выключает только докрутку во время стриминга (`LaunchedEffect` по `streamText` в `ChatUI.kt`); докрутка при открытии чата и при новых сообщениях остаётся.

## Версия 1.9.0 — инварианты
- **Три независимые опции одного пароля** (`VaultCfg`): шифрование чатов (`personas/characters/chats`, может быть пустым), `encKeys` (ключи провайдеров), `gate` (вход только по коду). Менять `encKeys`/`gate` можно только разблокированным (`vm.vaultSetEncKeys/vaultSetGate`).
- **Ключи провайдеров:** в памяти открыты; `Vault.forDisk` при `encKeys` пишет `apiKey`/`extraHeaders` как `vk1:<AES-GCM>` (aad `provider:<id>:key|hdr`), `Secure.enc` такие строки не трогает. `vaultLock` кладёт в память закрытые блоки, `vaultUnlock` открывает (`Vault.openKeys`). Закрытый провайдер (`Vault.keysLocked`) нельзя использовать: `generate`/`impersonate` пишут ошибку, `ProviderEditor` не даёт править ключ, `duplicateProvider` обнуляет ключи копии. Новый код, который читает `Provider.apiKey`, обязан учитывать `keysLocked`.
- **Вход по коду:** в `Root()` при `vault.enabled && vault.gate && !vaultUnlocked` вместо приложения рисуется только `UnlockScreen` (отмена = свернуть приложение).
- **Темы:** встроенная тема — функция `(Look) -> Look` (меняет только оформление, не раскладку); своя — `UserTheme(look)` без файлов (`Themes.portable`), применяется через `Themes.merge` (язык, `arch`, обои и картинка плашек остаются). Импорт чужого файла обязан идти через `Themes.sanitize`. Темы/шрифты в `Reset.global` не сбрасываются (`userThemes`, `fonts`, `archUnlocked`, `recentColors` — вне `Look`). Кнопки импорта/экспорта тем идут через `rememberVaultGate`.
- **Секрет Arch:** `Themes.secret` (процесс), открытие = `AppData.archUnlocked`; включение — `Look.arch` (накладка `archLook`). Любое применение другой темы ставит `arch=false`. Новые места с аватарками должны использовать `Avatar` (он сам подменяет логотип).
- **Цвета:** новые выборы цвета — только `ColorChoice(label, current, presets, onPick)`; цвета в `Look` — `Long` вида `0xFFRRGGBB`.
- **Кроппер:** аватарки персонажей и персон выбираются через `rememberAvatarPicker` (не `rememberPicker`); фон кроппера — `Palette.colors` (без кеша); геометрия — `CropMath` (тесты `Part5Test`).
- **Шрифты:** `Look.fontFamily = 3` + `Look.fontId`; `fontOf` берёт `Fonts.family(id)`, нет файла — системный. `Fonts.init` вызывается в `App.onCreate`.
- **Чат:** индикатор прокрутки — `ChatScrollBar` (`Look.scrollBar*`); удаление — `DeleteSheet` (по позициям сообщений, итог идёт в `vm.deleteMessages`); нажатие на сообщение без `indication` (иначе рисуется прямоугольник); общая вспышка нажатия — `LocalIndication` в `AppTheme` (`ripple` в цвет акцента). Кнопки редактора сообщения — сверху.
- **Частота экрана:** `MainActivity.applyHighRefresh` (максимальный режим при текущем разрешении), вызывается в `onCreate` и `onResume`.
- Код 1.9.0 не компилировался в среде разработки (нет Android SDK/сети): первая сборка — через `build.bat`/CI, сначала исправь ошибки компилятора.
