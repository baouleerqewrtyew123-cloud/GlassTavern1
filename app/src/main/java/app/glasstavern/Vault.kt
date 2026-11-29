package app.glasstavern

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Шифрование чатов (версия 1.5.0). Один пароль на всё хранилище.
 * Ключ: PBKDF2-HMAC-SHA256 (соль 16 байт, [VaultCrypto.ITER] итераций) → 256 бит. Шифр: AES-256-GCM (nonce 12 байт, тег 128 бит).
 * Пароль и ключ на диск не попадают: на диске лежат соль, число итераций и «проверочный» блок для сверки пароля.
 */
@Serializable
data class VaultCfg(
    val enabled: Boolean = false,
    val salt: String = "",                 // base64
    val iter: Int = VaultCrypto.ITER,
    val check: String = "",                // зашифрованная контрольная строка: по ней проверяется пароль
    /** длина пароля, если он состоит только из цифр (нужна для точек и автоотправки на цифровой клавиатуре); 0 = пароль не цифровой */
    val pinLen: Int = 0,
    val input: String = "pin",             // способ ввода по умолчанию: "pin" (цифровая клавиатура) | "text"
    val minLen: Int = 4,                   // минимальная длина НОВОГО пароля
    // что шифруется: чаты персоны, чаты персонажа, отдельные чаты
    val personas: List<String> = emptyList(),
    val characters: List<String> = emptyList(),
    val chats: List<String> = emptyList(),
    // экран ввода пароля
    val bg: String = "",                   // файл фона в avatars/; пусто = обычный фон приложения
    val bgDim: Float = 0.3f,
    val bgBlur: Int = 0,
    val showIdentity: Boolean = true,      // аватар и имя активной персоны на экране ввода
    val autoLockSec: Int = 60,             // 0 = сразу при выходе из приложения, -1 = только вручную
    val secure: Boolean = false,           // FLAG_SECURE: без скриншотов и превью в «недавних»
    // версия 1.9.0: независимые опции (все работают от одного пароля, область шифрования чатов может быть пустой)
    val gate: Boolean = false,             // в приложение можно войти только по коду (при запуске и после автоблокировки)
    val encKeys: Boolean = false,          // API-ключи и доп. заголовки провайдеров шифруются паролем (в data.json и в бэкапе)
)

object VaultCrypto {
    const val ITER = 600_000
    private val rnd = SecureRandom()

    fun newSalt(): ByteArray = ByteArray(16).also { rnd.nextBytes(it) }
    fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    fun unb64(s: String): ByteArray = Base64.getDecoder().decode(s)

    /** 256-битный ключ из пароля. Дорогая операция (сотни миллисекунд): вызывать не на главном потоке. */
    fun derive(password: String, salt: ByteArray, iter: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iter, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** base64(nonce ‖ шифртекст ‖ тег). [aad] привязывает блок к владельцу (id чата): блок нельзя подсунуть другому чату. */
    fun seal(key: ByteArray, plain: String, aad: String): String {
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        c.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return b64(iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    /** null = неверный ключ, повреждённые данные или чужой [aad]. */
    fun open(key: ByteArray, blob: String, aad: String): String? = runCatching {
        val raw = unb64(blob)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
        c.updateAAD(aad.toByteArray(Charsets.UTF_8))
        String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    }.getOrNull()
}

object Vault {
    const val PIN = "pin"
    const val TEXT = "text"
    private const val CHECK_TEXT = "glasstavern-vault-v1"

    fun isPin(p: String) = p.isNotEmpty() && p.all { it in '0'..'9' }

    /** Текст ошибки (русский ключ локализации) или null, если пароль подходит. */
    fun validate(password: String, input: String, minLen: Int): String? = when {
        password.length < minLen -> "Слишком короткий пароль"
        input == PIN && !isPin(password) -> "Цифровой пароль: только цифры"
        else -> null
    }

    /** Новая конфигурация хранилища и ключ. Сохраняет прочие настройки из [base] (область, экран ввода…). */
    fun create(password: String, base: VaultCfg, iter: Int = VaultCrypto.ITER): Pair<VaultCfg, ByteArray> {
        val salt = VaultCrypto.newSalt()
        val key = VaultCrypto.derive(password, salt, iter)
        val cfg = base.copy(
            enabled = true, salt = VaultCrypto.b64(salt), iter = iter,
            check = VaultCrypto.seal(key, CHECK_TEXT, "vault"),
            pinLen = if (isPin(password)) password.length else 0,
        )
        return cfg to key
    }

    /** Ключ, если пароль верный, иначе null. Медленно (PBKDF2): не вызывать на главном потоке. */
    fun keyFor(password: String, cfg: VaultCfg): ByteArray? = runCatching {
        if (!cfg.enabled || cfg.salt.isEmpty() || password.isEmpty()) return@runCatching null
        val key = VaultCrypto.derive(password, VaultCrypto.unb64(cfg.salt), cfg.iter)
        if (VaultCrypto.open(key, cfg.check, "vault") == CHECK_TEXT) key else null
    }.getOrNull()

    // ---------------------------------------------------------------- что защищено

    /** Чат шифруется, если включено шифрование и сработало любое из правил: чат выбран, или его персона, или его персонаж. */
    fun isProtected(d: AppData, c: Chat): Boolean {
        val v = d.vault
        return v.enabled && (c.id in v.chats || c.personaId in v.personas || c.characterId in v.characters)
    }

    /** Персона шифруется, если включено шифрование и она выбрана в области защиты. */
    fun isProtected(d: AppData, p: Persona): Boolean = d.vault.enabled && p.id in d.vault.personas

    // ---------------------------------------------------------------- персона ⇄ заглушка

    private class PHit(val p: Persona, val key: ByteArray, val blob: String)
    private val pcache = HashMap<String, PHit>()

    /**
     * Заглушка вместо персоны: вся карточка (имя, описание, характер, предыстория, инструкции, аватар) лежит в [Persona.sealed].
     * Имя и аватар остаются открытыми только если включено «Показывать аватар и имя» на экране ввода пароля (они там нужны).
     */
    @Synchronized fun stubPersona(p: Persona, key: ByteArray, keepIdentity: Boolean): Persona {
        val hit = pcache[p.id]
        val blob = if (hit != null && hit.p === p && hit.key === key) hit.blob else {
            VaultCrypto.seal(key, json.encodeToString(p.copy(locked = false, sealed = "")), "persona:" + p.id).also { pcache[p.id] = PHit(p, key, it) }
        }
        return Persona(id = p.id, name = if (keepIdentity) p.name else "", avatar = if (keepIdentity) p.avatar else "", locked = true, sealed = blob)
    }

    fun unsealPersona(p: Persona, key: ByteArray): Persona? {
        val s = VaultCrypto.open(key, p.sealed, "persona:" + p.id) ?: return null
        return runCatching { json.decodeFromString<Persona>(s).copy(locked = false, sealed = "") }.getOrNull()
    }

    // ---------------------------------------------------------------- API-ключи провайдеров (1.9.0)

    /** Префикс ключа, зашифрованного паролем (в отличие от `enc1:` из Keystore, который привязан к устройству). */
    const val KEYS = "vk1:"

    /** Ключ или заголовки провайдера сейчас закрыты (в памяти лежит блок, а не текст). */
    fun keysLocked(p: Provider): Boolean = p.apiKey.startsWith(KEYS) || p.extraHeaders.startsWith(KEYS)

    /** Шифрует apiKey и extraHeaders ключом хранилища; блок привязан к id провайдера. Уже зашифрованное не трогает. */
    fun sealKeys(p: Provider, key: ByteArray): Provider {
        fun s(v: String, tag: String) = if (v.isEmpty() || v.startsWith(KEYS)) v else KEYS + VaultCrypto.seal(key, v, "provider:" + p.id + ":" + tag)
        return p.copy(apiKey = s(p.apiKey, "key"), extraHeaders = s(p.extraHeaders, "hdr"))
    }

    /** Расшифровывает то, что удалось; что не подошло (чужой ключ, повреждение), остаётся закрытым блоком. */
    fun openKeys(p: Provider, key: ByteArray): Provider {
        fun o(v: String, tag: String) = if (!v.startsWith(KEYS)) v else VaultCrypto.open(key, v.removePrefix(KEYS), "provider:" + p.id + ":" + tag) ?: v
        return p.copy(apiKey = o(p.apiKey, "key"), extraHeaders = o(p.extraHeaders, "hdr"))
    }

    // ---------------------------------------------------------------- чат ⇄ заглушка

    // повторное шифрование неизменившегося чата не нужно: Chat иммутабелен, поэтому хватает сравнения по ссылке
    private class Hit(val chat: Chat, val key: ByteArray, val blob: String)
    private val cache = HashMap<String, Hit>()

    @Synchronized fun clearCache() { cache.clear(); pcache.clear() }

    /**
     * Заглушка вместо чата: весь чат (название, сообщения, свайпы, заметка, сводка, настройки) лежит в [Chat.sealed].
     * Открытыми остаются только служебные поля, нужные для списков и ветвления.
     */
    @Synchronized fun stub(c: Chat, key: ByteArray): Chat {
        val hit = cache[c.id]
        val blob = if (hit != null && hit.chat === c && hit.key === key) hit.blob else {
            VaultCrypto.seal(key, json.encodeToString(c.copy(locked = false, sealed = "")), c.id).also { cache[c.id] = Hit(c, key, it) }
        }
        return Chat(
            id = c.id, characterId = c.characterId, personaId = c.personaId, title = "", messages = emptyList(),
            updated = c.updated, parentId = c.parentId, branchFrom = c.branchFrom, created = c.created, locked = true, sealed = blob,
        )
    }

    /** Чат из заглушки или null, если ключ не подходит / данные повреждены. */
    fun unseal(c: Chat, key: ByteArray): Chat? {
        val s = VaultCrypto.open(key, c.sealed, c.id) ?: return null
        return runCatching { json.decodeFromString<Chat>(s).copy(locked = false, sealed = "") }.getOrNull()
    }

    /**
     * Что реально пишется на диск и в бэкап: защищённые чаты — только зашифрованными.
     * Заглушки (чаты, которые не открыты) идут как есть. Если ключа нет, а открытый защищённый чат всё же есть
     * (такого не должно быть: см. VM.vaultLock), он пишется как есть, чтобы не потерять данные.
     */
    fun forDisk(d: AppData, key: ByteArray?): AppData {
        if (!d.vault.enabled || key == null) return d
        return d.copy(
            chats = d.chats.map { c -> if (!c.locked && isProtected(d, c)) stub(c, key) else c },
            personas = d.personas.map { p -> if (!p.locked && isProtected(d, p)) stubPersona(p, key, d.vault.showIdentity) else p },
            providers = if (d.vault.encKeys) d.providers.map { sealKeys(it, key) } else d.providers,
        )
    }
}
