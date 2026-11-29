package app.glasstavern

import androidx.compose.ui.text.font.FontFamily
import kotlinx.serialization.Serializable
import java.io.File

/** Импортированный пользователем шрифт. Сам файл лежит в `filesDir/fonts/<id>.ttf|otf`, в данных хранится только имя. */
@Serializable
data class FontItem(
    val id: String = uid(),
    val name: String = "Шрифт",
)

/** Чистая логика шрифтов (без Android): проверка файла и имя для списка. Проверяется юнит-тестами. */
object FontRules {
    const val MAX_BYTES = 25_000_000

    private fun tag(b: ByteArray): String = if (b.size >= 4) String(b, 0, 4, Charsets.ISO_8859_1) else ""

    /** По первым байтам: TrueType (00 01 00 00 или «true»), OpenType с CFF («OTTO») или коллекция («ttcf»). */
    fun isFont(b: ByteArray): Boolean {
        if (b.size < 12 || b.size > MAX_BYTES) return false
        val t = tag(b)
        val ttf = b[0] == 0.toByte() && b[1] == 1.toByte() && b[2] == 0.toByte() && b[3] == 0.toByte()
        return ttf || t == "OTTO" || t == "true" || t == "ttcf"
    }

    /** Расширение для файла на диске: otf для «OTTO», иначе ttf. */
    fun ext(b: ByteArray): String = if (tag(b) == "OTTO") "otf" else "ttf"

    /** «My_Cool-Font.ttf» → «My Cool Font». */
    fun cleanName(fileName: String): String =
        fileName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim().take(40).ifBlank { "Шрифт" }
}

/**
 * Свои шрифты (версия 1.9.0). Файлы хранятся отдельно от данных (`filesDir/fonts`), в `AppData.fonts` — только список имён.
 * В бэкап файлы шрифтов не попадают: на другом устройстве шрифт нужно импортировать заново (пока файла нет, используется системный).
 */
object Fonts {
    private var dir: File? = null
    private val cache = HashMap<String, FontFamily>()

    fun init(filesDir: File) {
        dir = File(filesDir, "fonts").also { it.mkdirs() }
    }

    private fun fileOf(id: String): File? {
        if (id.isBlank()) return null
        return dir?.listFiles()?.firstOrNull { it.name.startsWith("$id.") }
    }

    fun exists(id: String): Boolean = fileOf(id) != null

    /** Сохраняет шрифт на диск и проверяет, что система его открывает. null = это не шрифт или файл повреждён. */
    fun install(bytes: ByteArray, fileName: String): FontItem? {
        val d = dir ?: return null
        if (!FontRules.isFont(bytes)) return null
        val id = uid()
        val f = File(d, id + "." + FontRules.ext(bytes))
        return try {
            f.writeBytes(bytes)
            val tf = android.graphics.Typeface.createFromFile(f)
            if (tf == null) { f.delete(); null } else FontItem(id, FontRules.cleanName(fileName))
        } catch (e: Throwable) {
            runCatching { f.delete() }
            null
        }
    }

    @Synchronized
    fun remove(id: String) {
        cache.remove(id)
        fileOf(id)?.let { runCatching { it.delete() } }
    }

    /** Семейство для Compose или null, если файла нет / он не открывается. Результат кешируется. */
    @Synchronized
    fun family(id: String): FontFamily? {
        if (id.isBlank()) return null
        cache[id]?.let { return it }
        val f = fileOf(id) ?: return null
        val fam = try {
            FontFamily(android.graphics.Typeface.createFromFile(f))
        } catch (e: Throwable) {
            null
        }
        if (fam != null) cache[id] = fam
        return fam
    }
}
