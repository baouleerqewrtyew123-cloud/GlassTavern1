package app.glasstavern

import kotlinx.serialization.Serializable

/**
 * Секретный код стирания (версия 1.7.0). Сам код нигде не хранится: на диске лежат соль, число итераций и хэш PBKDF2-HMAC-SHA256.
 * [len] открыт намеренно: по нему быстро отсеиваются обычные сообщения и пароли, и дорогой хэш считается только при совпадении длины.
 */
@Serializable
data class PanicCfg(
    val salt: String = "",
    val hash: String = "",
    val len: Int = 0,
    val iter: Int = Panic.ITER,
) {
    val enabled: Boolean get() = hash.isNotEmpty() && len > 0
}

/** Стирание данных по секретному коду. Чистая логика без Android: проверяется юнит-тестами. */
object Panic {
    const val ITER = 100_000
    const val MIN_LEN = 4

    /** Текст ошибки (русский ключ локализации) или null, если код подходит. */
    fun validate(code: String): String? = if (code.length < MIN_LEN) "Слишком короткий код" else null

    fun create(code: String, iter: Int = ITER): PanicCfg {
        val salt = VaultCrypto.newSalt()
        return PanicCfg(salt = VaultCrypto.b64(salt), hash = VaultCrypto.b64(VaultCrypto.derive(code, salt, iter)), len = code.length, iter = iter)
    }

    /** Дорогая операция (PBKDF2): вызывать не на главном потоке, если можно. Сначала сверяется длина. */
    fun matches(code: String, cfg: PanicCfg): Boolean = runCatching {
        if (!cfg.enabled || code.length != cfg.len) return@runCatching false
        val got = VaultCrypto.derive(code, VaultCrypto.unb64(cfg.salt), cfg.iter)
        java.security.MessageDigest.isEqual(got, VaultCrypto.unb64(cfg.hash))
    }.getOrDefault(false)

    /** Файлы, которые переживают стирание: обои, картинка плашек и фон экрана пароля (это настройки, а не данные). */
    fun keepFiles(d: AppData): Set<String> = setOf(d.look.wallpaper, d.look.sheetBg, d.vault.bg).filter { it.isNotBlank() }.toSet()

    /**
     * До заводских: стираются ВСЕ чаты, персоны и персонажи (вместе с вложениями и аватарками на диске, см. [Store]).
     * Остаётся пустая персона по умолчанию. Остальное не трогается: провайдеры и ключи, пресеты, лорбуки, внешний вид,
     * плагины и их данные, настройки и пароль шифрования (его список защищённых чатов/персон/персонажей очищается: защищать нечего).
     */
    fun wipe(d: AppData, personaName: String): AppData {
        val p = Persona(name = personaName)
        return d.copy(
            characters = emptyList(), chats = emptyList(), personas = listOf(p), activePersona = p.id,
            vault = d.vault.copy(personas = emptyList(), characters = emptyList(), chats = emptyList()),
        )
    }
}

/** Сброс настроек. Данные (сообщения, карточки, заметки, статистика) не трогаются. Чистая логика: проверяется юнит-тестами. */
object Reset {
    /**
     * Персональные настройки: всё, что задано отдельно для чата и для персонажа, возвращается к общим
     * (провайдер, модель, параметры генерации, заметка автора, пресет персонажа). Зашифрованные закрытые чаты пропускаются.
     */
    fun personal(d: AppData): AppData = d.copy(
        chats = d.chats.map { c ->
            if (c.locked) c else c.copy(providerId = "", model = "", gen = GenOverrides(), note = AuthorNote())
        },
        characters = d.characters.map { it.copy(providerId = "", presetId = "", gen = GenOverrides(), note = AuthorNote()) },
    )

    /**
     * Глобальные настройки: внешний вид и язык (в т.ч. тема Arch), общая заметка автора, имперсонация, номера и время сообщений,
     * настройки плагинов (плагины выключаются; статистика остаётся), параметры запросов у провайдеров.
     * Не трогаются: адреса, ключи и модели провайдеров, пресеты, лорбуки, персонажи, персоны, чаты, данные плагинов, шифрование и секретный код.
     */
    fun global(d: AppData): AppData = d.copy(
        look = Look(),
        note = AuthorNote(),
        imp = ImpersonationCfg(),
        msgMeta = MsgMeta(),
        plugins = d.plugins.mapValues { (_, st) -> st.copy(enabled = false, values = st.values.filterKeys { it.startsWith("stat.") }) },
        providers = d.providers.map { it.copy(gen = GenOverrides(), tokensParam = "auto", sendTopP = true, sendPenalties = true, extraBody = "") },
    )
}
