package app.glasstavern

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Шифрование API-ключей на диске ключом из Android Keystore (AES-256-GCM). В памяти и в бэкапе-файле ключи открытые. */
object Secure {
    private const val ALIAS = "glasstavern_secrets"
    private const val PREFIX = "enc1:"

    private fun key(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build(),
            )
        }.generateKey()
    }.getOrNull()

    fun enc(s: String): String {
        if (s.isEmpty() || s.startsWith(PREFIX) || s.startsWith(Vault.KEYS)) return s
        val k = key() ?: return s
        return runCatching {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, k)
            PREFIX + Base64.encodeToString(c.iv + c.doFinal(s.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        }.getOrDefault(s)
    }

    /** Если расшифровать не удалось (ключ Keystore утерян), возвращается пустая строка: ключ придётся ввести заново. */
    fun dec(s: String): String {
        if (!s.startsWith(PREFIX)) return s
        val k = key() ?: return ""
        return runCatching {
            val raw = Base64.decode(s.removePrefix(PREFIX), Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, raw.copyOfRange(0, 12)))
            String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
        }.getOrDefault("")
    }

    fun seal(d: AppData): AppData = d.copy(providers = d.providers.map { it.copy(apiKey = enc(it.apiKey), extraHeaders = enc(it.extraHeaders)) })
    fun open(d: AppData): AppData = d.copy(providers = d.providers.map { it.copy(apiKey = dec(it.apiKey), extraHeaders = dec(it.extraHeaders)) })
}
