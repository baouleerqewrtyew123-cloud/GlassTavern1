package app.glasstavern

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; isLenient = true; prettyPrint = false }

/** Хранилище в одном JSON-файле. Запись с задержкой (debounce) в фоне, чтение один раз при старте. */
class Store(private val ctx: Context) {
    private val file = File(ctx.filesDir, "data.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    val avatarDir: File get() = File(ctx.filesDir, "avatars").also { it.mkdirs() }

    fun load(): AppData = try {
        if (file.exists()) Secure.open(json.decodeFromString<AppData>(file.readText())) else AppData()
    } catch (e: Exception) {
        // битый файл не должен ронять приложение
        runCatching { file.copyTo(File(ctx.filesDir, "data.broken.json"), overwrite = true) }
        AppData()
    }

    /** [key] — ключ хранилища чатов (null, если оно заблокировано): защищённые чаты пишутся на диск только зашифрованными. */
    fun save(data: AppData, key: ByteArray? = null) {
        job?.cancel()
        job = scope.launch {
            delay(400)
            write(data, key)
        }
    }

    private fun write(data: AppData, key: ByteArray?) {
        val tmp = File(ctx.filesDir, "data.tmp")
        tmp.writeText(json.encodeToString(Secure.seal(Vault.forDisk(data, key))))
        tmp.renameTo(file)
    }

    /**
     * Стирание данных: запись без задержки, затем с диска удаляются все картинки (аватарки, вложения),
     * кроме [keep] (обои и фоны — это настройки), и копия битого файла. Отложенная запись отменяется.
     */
    fun wipeNow(data: AppData, key: ByteArray?, keep: Set<String>) {
        val prev = job
        job = scope.launch {
            prev?.cancelAndJoin()   // дописывающаяся прежняя запись не должна перетереть чистый файл
            write(data, key)
            avatarDir.listFiles()?.forEach { if (it.name !in keep) runCatching { it.delete() } }
            runCatching { File(ctx.filesDir, "data.broken.json").delete() }
        }
    }

    /** Удалить картинки, которые больше никому не нужны (например, старые обои после сброса настроек). */
    fun deleteImages(names: Collection<String>) {
        val list = names.filter { it.isNotBlank() }
        if (list.isEmpty()) return
        scope.launch { list.forEach { runCatching { File(avatarDir, it).delete() } } }
    }

    /** Сохранить картинку (аватар/обои) из байтов, вернуть имя файла. */
    fun saveImage(bytes: ByteArray, ext: String = "png"): String {
        val name = uid() + "." + ext
        File(avatarDir, name).writeBytes(bytes)
        return name
    }

    fun imageFile(name: String): File? = if (name.isBlank()) null else File(avatarDir, name).takeIf { it.exists() }

    /** Бэкап: защищённые чаты в нём зашифрованы так же, как на диске (пароль для них тот же). */
    fun exportJson(data: AppData, key: ByteArray? = null): String = json.encodeToString(Vault.forDisk(data, key))
    fun importJson(text: String): AppData = json.decodeFromString(text)
}
