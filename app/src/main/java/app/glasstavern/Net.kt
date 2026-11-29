package app.glasstavern

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Сообщение для API. images — имена файлов в хранилище, превращаются в data-URL прямо перед отправкой. */
data class Msg(val role: String, val text: String, val images: List<String> = emptyList())

/** Ошибка API с HTTP-кодом; retryable — имеет смысл повторить (429, 5xx, 408). */
class ApiError(val code: Int, message: String, val retryable: Boolean) : IOException(message)

object Providers {
    val KINDS = listOf("openai", "openrouter", "anthropic", "openclaw", "custom")

    /** "openai" уточняется по адресу, чтобы старые провайдеры работали правильно без ручной настройки. */
    fun kindOf(p: Provider): String {
        if (p.kind != "openai") return p.kind
        val u = p.baseUrl.lowercase()
        return when {
            "openrouter.ai" in u -> "openrouter"
            "anthropic.com" in u -> "anthropic"
            else -> "openai"
        }
    }

    fun kindLabel(k: String) = when (k) {
        "openai" -> "OpenAI-compatible"; "openrouter" -> "OpenRouter"; "anthropic" -> "Anthropic"
        "openclaw" -> "OpenClaw"; else -> "Custom"
    }

    /** Модели «рассуждения» OpenAI: не принимают temperature/top_p и требуют max_completion_tokens. */
    fun reasoning(model: String): Boolean = Regex("^(o\\d|gpt-5)", RegexOption.IGNORE_CASE).containsMatchIn(model.substringAfterLast('/'))
}

/** Клиент для OpenAI-совместимых API (стриминг SSE и обычный режим). Параметры подстраиваются под тип провайдера. */
object Net {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)   // стрим может идти долго
        .retryOnConnectionFailure(true)
        .build()

    /** Добавляет схему, если её забыли: локальные адреса получают http://, остальные https://. */
    fun normalizeUrl(raw: String): String {
        var u = raw.trim().trimEnd('/')
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) {
            val host = u.substringBefore('/').substringBefore(':')
            val local = host == "localhost" || host.startsWith("127.") || host.startsWith("192.168.") ||
                host.startsWith("10.") || host.endsWith(".local")
            u = (if (local) "http://" else "https://") + u
        }
        return u
    }

    private fun builder(p: Provider, path: String): Request.Builder {
        val b = Request.Builder().url(normalizeUrl(p.baseUrl) + path)
        if (p.apiKey.isNotBlank()) b.header("Authorization", "Bearer ${p.apiKey.trim()}")
        if (Providers.kindOf(p) == "openrouter") { b.header("HTTP-Referer", "https://github.com/glasstavern"); b.header("X-Title", "GlassTavern") }
        p.extraHeaders.lines().forEach { l ->
            val i = l.indexOf(':')
            if (i > 0) runCatching { b.header(l.substring(0, i).trim(), l.substring(i + 1).trim()) }
        }
        return b
    }

    /** Понятное сообщение об ошибке из HTTP-ответа. */
    private fun apiError(code: Int, body: String): ApiError {
        val detail = runCatching {
            val o = json.parseToJsonElement(body).jsonObject
            val e = o["error"]
            (e as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: (e as? JsonPrimitive)?.contentOrNull
                ?: o["message"]?.jsonPrimitive?.contentOrNull
        }.getOrNull() ?: body.take(300)
        val head = when (code) {
            401, 403 -> tr("Неверный ключ API или нет доступа")
            404 -> tr("Адрес, путь чата или модель не найдены")
            408 -> tr("Тайм-аут запроса")
            413 -> tr("Запрос слишком большой для модели")
            429 -> tr("Слишком много запросов или закончился лимит")
            in 500..599 -> tr("Ошибка на стороне сервера")
            else -> tr("Ошибка запроса")
        }
        return ApiError(code, "$head (HTTP $code)" + if (detail.isNotBlank()) ": $detail" else "", code == 429 || code == 408 || code in 500..599)
    }

    fun transient(e: Throwable): Boolean = when (e) {
        is ApiError -> e.retryable
        is CancellationException -> false
        is IOException -> true
        else -> false
    }

    /** Разбор пользовательских параметров запроса. */
    fun parseExtra(text: String): Result<JsonObject> = runCatching {
        if (text.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(text).jsonObject
    }

    /** Список моделей провайдера (GET /models). */
    suspend fun models(p: Provider): List<String> = withContext(Dispatchers.IO) {
        client.newCall(builder(p, "/models").get().build()).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw apiError(r.code, text)
            val root = json.parseToJsonElement(text).jsonObject
            val arr = root["data"]?.jsonArray ?: root["models"]?.jsonArray ?: JsonArray(emptyList())
            arr.mapNotNull {
                (it as? JsonObject)?.get("id")?.jsonPrimitive?.contentOrNull
                    ?: (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull
            }.sorted()
        }
    }

    /** Тело запроса с учётом возможностей провайдера. */
    fun body(p: Provider, e: Eff, msgs: List<Msg>, dataUrl: (String) -> String?, stream: Boolean = e.stream): JsonObject {
        val kind = Providers.kindOf(p)
        val reasoning = kind == "openai" && Providers.reasoning(p.model)
        val samplers = kind != "openclaw" && !reasoning
        val tokensKey = when {
            p.tokensParam == "max_tokens" || p.tokensParam == "max_completion_tokens" -> p.tokensParam
            kind == "openclaw" || reasoning -> "max_completion_tokens"
            else -> "max_tokens"
        }
        val base = buildJsonObject {
            put("model", p.model)
            put("stream", stream)
            if (samplers) {
                put("temperature", e.temperature)
                // top_p = 1 — значение по умолчанию; не отправляем, чтобы не ломать API, где temperature и top_p взаимоисключающи
                if (p.sendTopP && kind != "anthropic" && e.topP < 1.0) put("top_p", e.topP)
                if (p.sendPenalties && kind != "anthropic") {
                    if (e.frequencyPenalty != 0.0) put("frequency_penalty", e.frequencyPenalty)
                    if (e.presencePenalty != 0.0) put("presence_penalty", e.presencePenalty)
                }
            }
            put(tokensKey, e.maxTokens)
            putJsonArray("messages") {
                msgs.forEach { m ->
                    val urls = if (p.vision) m.images.mapNotNull(dataUrl) else emptyList()
                    addJsonObject {
                        put("role", m.role)
                        if (urls.isEmpty()) put("content", m.text)
                        else putJsonArray("content") {
                            addJsonObject { put("type", "text"); put("text", m.text.ifBlank { "Look at the image." }) }
                            urls.forEach { u ->
                                addJsonObject {
                                    put("type", "image_url")
                                    putJsonObject("image_url") { put("url", u) }
                                }
                            }
                        }
                    }
                }
            }
        }
        // пользовательские параметры перекрывают всё; null удаляет ключ
        val extra = parseExtra(p.extraBody).getOrNull() ?: return base
        val merged = LinkedHashMap<String, JsonElement>(base)
        extra.forEach { (k, v) -> if (v is JsonNull) merged.remove(k) else merged[k] = v }
        return JsonObject(merged)
    }

    private fun contentText(el: JsonElement?): String = when (el) {
        null, is JsonNull -> ""
        is JsonPrimitive -> el.contentOrNull.orEmpty()
        is JsonArray -> el.joinToString("") { (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty() }
        else -> ""
    }

    private fun readWhole(text: String): String {
        val root = json.parseToJsonElement(text).jsonObject
        root["error"]?.let { er ->
            throw IOException((er as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: er.toString().take(300))
        }
        return contentText(root["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject?.get("content"))
    }

    /** Поток кусков текста ответа. При stream=false (или если сервер ответил обычным JSON) приходит один кусок. */
    fun chat(p: Provider, e: Eff, msgs: List<Msg>, dataUrl: (String) -> String?): Flow<String> = callbackFlow {
        val callRef = java.util.concurrent.atomic.AtomicReference<okhttp3.Call?>(null)
        val job = launch(Dispatchers.IO) {
            try {
                val body = body(p, e, msgs, dataUrl).toString()
                val req = builder(p, p.chatPath.ifBlank { "/chat/completions" })
                    .header("Accept", if (e.stream) "text/event-stream" else "application/json")
                    .post(body.toRequestBody("application/json".toMediaType())).build()
                val c = client.newCall(req)
                callRef.set(c)
                c.execute().use { r ->
                    if (!r.isSuccessful) throw apiError(r.code, r.body?.string().orEmpty())
                    val src = r.body!!.source()
                    val isSse = r.header("Content-Type").orEmpty().contains("event-stream", true)
                    if (!e.stream || !isSse) {
                        trySend(readWhole(src.readUtf8()))
                    } else {
                        while (!src.exhausted()) {
                            val line = src.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val d = line.removePrefix("data:").trim()
                            if (d.isEmpty()) continue
                            if (d == "[DONE]") break
                            val obj = runCatching { json.parseToJsonElement(d).jsonObject }.getOrNull() ?: continue
                            obj["error"]?.let { er ->
                                throw IOException((er as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull ?: er.toString().take(300))
                            }
                            val piece = contentText(obj["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("delta")?.jsonObject?.get("content"))
                            if (piece.isNotEmpty()) trySend(piece)
                        }
                    }
                }
                close()
            } catch (t: Throwable) {
                close(t)
            }
        }
        awaitClose { callRef.get()?.cancel(); job.cancel() }
    }

    /** Проверка соединения: настоящий минимальный запрос чата (без стриминга) + список моделей, если он доступен. */
    suspend fun test(p: Provider): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val t0 = System.currentTimeMillis()
        val c = client.newBuilder().readTimeout(40, TimeUnit.SECONDS).build()
        val eff = Eff(0.2, 1.0, 32, 1000, false, 0.0, 0.0)
        try {
            val body = body(p, eff, listOf(Msg("user", "Reply with one word: ok")), { null }, stream = false).toString()
            val req = builder(p, p.chatPath.ifBlank { "/chat/completions" })
                .post(body.toRequestBody("application/json".toMediaType())).build()
            val reply = c.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (!r.isSuccessful) throw apiError(r.code, text)
                readWhole(text)
            }
            val ms = System.currentTimeMillis() - t0
            val n = runCatching { models(p).size }.getOrNull()
            true to (tr("Соединение работает") + " · $ms ms" + (n?.let { " · " + tr("Моделей: $it") } ?: "") +
                if (reply.isNotBlank()) " · «${reply.trim().take(40)}»" else "")
        } catch (t: Throwable) {
            false to (t.message ?: t.toString())
        }
    }
}
