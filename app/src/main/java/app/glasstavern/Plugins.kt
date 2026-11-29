package app.glasstavern

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable

// ------------------------------------------------------------------ модель

/** Описание одной настройки плагина. type: toggle | text | number | choice. Значения хранятся строками. */
@Serializable
data class PluginSettingDef(
    val key: String,
    val title: String,
    val type: String = "toggle",
    val default: String = "",
    val options: List<String> = emptyList(),
)

/** Метаданные плагина. Одинаково описывает встроенные и сторонние плагины (последние приходят из JSON-манифеста). */
@Serializable
data class PluginManifest(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val author: String = "",
    val description: String = "",
    val builtIn: Boolean = false,
    val settings: List<PluginSettingDef> = emptyList(),
)

/** Сохраняемое состояние плагина. */
@Serializable
data class PluginState(
    val enabled: Boolean = false,
    val values: Map<String, String> = emptyMap(),
    /** счётчик использований (для плагинов, у которых он есть) */
    val uses: Int = 0,
)

// ------------------------------------------------------------------ реестр

class PluginPanel(val replacesSettings: Boolean, val content: @Composable () -> Unit)

/** Контекст, который получает код плагина: доступ к его включённости и настройкам. */
class PluginCtx(private val vm: VM, val manifest: PluginManifest) {
    val enabled: Boolean get() = vm.pluginEnabled(manifest.id)
    fun setting(key: String): String = vm.pluginSetting(manifest, key)
}

/** Точка расширения: плагин может дорисовать что-то под сообщением. */
typealias MessageDecorator = @Composable (PluginCtx, Message, String) -> Unit

object PluginRegistry {
    private val ID = Regex("[a-z0-9]+(\\.[a-z0-9_-]+)+")
    private val builtIn = LinkedHashMap<String, PluginManifest>()
    private val decorators = LinkedHashMap<String, MessageDecorator>()
    private val panels = LinkedHashMap<String, PluginPanel>()

    /** Своя панель плагина в менеджере плагинов. replacesSettings = плагин рисует настройки сам (например, с проверкой перед сохранением). */
    fun registerPanel(id: String, replacesSettings: Boolean, content: @Composable () -> Unit) { panels[id] = PluginPanel(replacesSettings, content) }
    fun panel(id: String): PluginPanel? = panels[id]

    fun validId(id: String) = ID.matches(id)

    /** Регистрация встроенного плагина. Возвращает false, если id некорректен или уже занят. */
    fun registerBuiltIn(m: PluginManifest, decorator: MessageDecorator? = null): Boolean {
        if (!validId(m.id) || builtIn.containsKey(m.id)) return false
        builtIn[m.id] = m.copy(builtIn = true)
        if (decorator != null) decorators[m.id] = decorator
        return true
    }

    fun builtIns(): List<PluginManifest> = builtIn.values.toList()
    fun manifest(id: String): PluginManifest? = builtIn[id]
    fun decorators(): Map<String, MessageDecorator> = decorators

    init {
        registerBuiltIn(NotesPlugin.manifest)
        registerBuiltIn(CoinPlugin.manifest)
        registerBuiltIn(DevilPlugin.manifest)
        registerBuiltIn(StoryPlugin.manifest)
        registerPanel(NotesPlugin.ID, false) { NotesPanel() }
        registerPanel(CoinPlugin.ID, true) { CoinPanel() }
        registerPanel(DevilPlugin.ID, true) { DevilPanel() }
        registerPanel(StoryPlugin.ID, true) { StoryPanel() }
        registerBuiltIn(
            PluginManifest(
                id = "builtin.message-stats", name = "Статистика сообщений", version = "1.0.0", author = "GlassTavern",
                description = "Показывает под сообщениями число слов и символов.",
                settings = listOf(
                    PluginSettingDef("mode", "Что показывать", "choice", "слова и символы", listOf("слова", "символы", "слова и символы")),
                    PluginSettingDef("assistantOnly", "Только ответы персонажа", "toggle", "false"),
                ),
            ),
        ) { ctx, m, text ->
            if (text.isNotBlank() && !(ctx.setting("assistantOnly") == "true" && m.role == "user")) {
                val words = text.trim().split(Regex("\\s+")).size
                val chars = text.length
                val label = when (ctx.setting("mode")) {
                    "слова" -> "$words слов"
                    "символы" -> "$chars симв."
                    else -> "$words слов · $chars симв."
                }
                Text(label, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), fontSize = 10.sp,
                    color = LocalContentColor.current.copy(alpha = 0.45f))
            }
        }
    }
}

// ------------------------------------------------------------------ операции над состоянием (расширения VM)

fun VM.allPlugins(): List<PluginManifest> = PluginRegistry.builtIns() + data.externalPlugins
fun VM.pluginEnabled(id: String): Boolean = data.plugins[id]?.enabled ?: false

fun VM.pluginSetting(m: PluginManifest, key: String): String =
    data.plugins[m.id]?.values?.get(key) ?: m.settings.firstOrNull { it.key == key }?.default.orEmpty()

fun VM.setPluginEnabled(id: String, on: Boolean) {
    if (!on) PluginPending.clearPlugin(id)   // выключенный плагин не оставляет ничего, что могло бы уйти в промпт
    update { d -> d.copy(plugins = d.plugins + (id to (d.plugins[id] ?: PluginState()).copy(enabled = on))) }
}

fun VM.setPluginSetting(id: String, key: String, value: String) = update { d ->
    val st = d.plugins[id] ?: PluginState()
    d.copy(plugins = d.plugins + (id to st.copy(values = st.values + (key to value))))
}

/** Импорт стороннего плагина из JSON-манифеста. Возвращает строку-причину ошибки (ключ локализации) или null при успехе. */
fun VM.importPluginManifest(text: String): String? {
    val m = try { json.decodeFromString<PluginManifest>(text) } catch (e: Exception) { return "Файл не является манифестом плагина" }
    if (m.name.isBlank() || m.version.isBlank()) return "нужны name и version"
    if (!PluginRegistry.validId(m.id)) return "некорректный id (пример: author.my-plugin)"
    if (allPlugins().any { it.id == m.id }) return "плагин с таким id уже есть"
    val clean = m.copy(builtIn = false, settings = m.settings.filter { it.key.isNotBlank() }.distinctBy { it.key })
    update { it.copy(externalPlugins = it.externalPlugins + clean) }
    return null
}

fun VM.removePlugin(id: String) = update { d ->
    d.copy(externalPlugins = d.externalPlugins.filter { it.id != id }, plugins = d.plugins - id)
}

// ------------------------------------------------------------------ точка расширения в чате

@Composable
fun PluginDecorations(m: Message, text: String) {
    val vm = LocalVM.current
    PluginRegistry.decorators().forEach { (id, deco) ->
        val man = PluginRegistry.manifest(id)
        if (man != null && vm.pluginEnabled(id)) deco(PluginCtx(vm, man), m, text)
    }
}

// ------------------------------------------------------------------ экран

@Composable
fun PluginsTab(nav: Nav) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    var expanded by remember { mutableStateOf<String?>(null) }
    var confirmDel by remember { mutableStateOf<PluginManifest?>(null) }
    val add = rememberPicker("*/*") { b ->
        val err = vm.importPluginManifest(String(b, Charsets.UTF_8))
        Toast.makeText(ctx, if (err == null) tr("Плагин добавлен") else tr("Не удалось добавить плагин") + ": " + tr(err), Toast.LENGTH_LONG).show()
    }
    val addG = rememberVaultGate(add)
    val builtIns = PluginRegistry.builtIns()
    val ext = vm.data.externalPlugins

    Column(Modifier.fillMaxSize()) {
        TopBar("Плагины") {
            IconBtn(Icons.Filled.BarChart, { nav.push(ScStats) })
            IconBtn(Icons.Filled.Add, addG)
        }
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { SectionTitle("ВСТРОЕННЫЕ") }
            items(builtIns, key = { it.id }) { p -> PluginCard(p, expanded == p.id, { expanded = if (expanded == p.id) null else p.id }, null) }
            item { SectionTitle("СТОРОННИЕ") }
            if (ext.isEmpty()) item {
                Text("Сторонних плагинов нет. Добавь манифест .json: id, name, version, settings…", fontSize = 12.sp,
                    color = LocalContentColor.current.copy(alpha = 0.6f))
            }
            items(ext, key = { it.id }) { p -> PluginCard(p, expanded == p.id, { expanded = if (expanded == p.id) null else p.id }) { confirmDel = p } }
            item {
                Text("Сторонние плагины пока регистрируются по манифесту (метаданные и настройки). Исполняемый код плагинов появится позже.",
                    fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp), color = LocalContentColor.current.copy(alpha = 0.5f))
            }
        }
    }
    confirmDel?.let { p ->
        ConfirmDialog("Удалить плагин?", "Плагин будет удалён вместе с его настройками.", {
            vm.removePlugin(p.id); if (expanded == p.id) expanded = null; confirmDel = null
        }, { confirmDel = null })
    }
}

@Composable
private fun PluginCard(p: PluginManifest, open: Boolean, onToggleOpen: () -> Unit, onRemove: (() -> Unit)?) {
    val vm = LocalVM.current
    val on = vm.pluginEnabled(p.id)
    var confirmReset by remember { mutableStateOf(false) }
    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth().clickable(onClick = onToggleOpen), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, fontWeight = FontWeight.SemiBold)
                    val meta = buildString {
                        append(tr("Версия")).append(" ").append(p.version)
                        if (p.author.isNotBlank()) append(" · ").append(p.author)
                        append(" · ").append(tr(if (p.builtIn) "Встроенный" else "Сторонний"))
                    }
                    Text(meta, fontSize = 11.sp, color = LocalContentColor.current.copy(alpha = 0.55f))
                }
                Switch(on, { vm.setPluginEnabled(p.id, it) })
            }
            if (p.description.isNotBlank()) Text(p.description, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp),
                color = LocalContentColor.current.copy(alpha = 0.75f))
            AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(Modifier.padding(top = 8.dp)) {
                    val faint = LocalContentColor.current.copy(alpha = 0.55f)
                    val uses = vm.data.plugins[p.id]?.uses ?: 0
                    Text(raw("ID: " + p.id + (if (uses > 0) " · " + tr("Использований") + ": " + uses else "")), fontSize = 11.sp, color = faint)
                    PluginHealth.last(p.id)?.let { Text(raw(tr("Последняя ошибка плагина") + ": " + it), fontSize = 11.sp, color = Color(0xFFFFB04D)) }
                    val panel = PluginRegistry.panel(p.id)
                    if (panel != null) panel.content()
                    if (panel == null || !panel.replacesSettings) {
                        SectionTitle("Настройки плагина")
                        if (p.settings.isEmpty()) Text("У этого плагина нет настроек.", fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f))
                        p.settings.forEach { def -> PluginSettingRow(p, def) }
                    }
                    if (p.settings.isNotEmpty()) GButton("Сбросить настройки плагина", { confirmReset = true }, Modifier.fillMaxWidth().padding(top = 10.dp), icon = Icons.Filled.Refresh)
                    if (onRemove != null) GButton("Удалить плагин", onRemove, Modifier.fillMaxWidth().padding(top = 10.dp), icon = Icons.Filled.Delete)
                }
            }
        }
    }
    if (confirmReset) ConfirmDialog("Сбросить настройки плагина?", "Настройки вернутся к значениям по умолчанию. Данные плагина (заметки, история) и статистика сохранятся.", {
        vm.resetPlugin(p.id); confirmReset = false
    }, { confirmReset = false })
}

@Composable
private fun PluginSettingRow(p: PluginManifest, def: PluginSettingDef) {
    val vm = LocalVM.current
    val v = vm.pluginSetting(p, def.key)
    when (def.type) {
        "text", "number" -> Field(def.title, v, { vm.setPluginSetting(p.id, def.key, it) }, number = def.type == "number")
        "choice" -> {
            Text(def.title, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
            ChipRow { def.options.forEach { o -> Chip(o, o == v) { vm.setPluginSetting(p.id, def.key, o) } } }
        }
        else -> GSwitch(def.title, v == "true") { vm.setPluginSetting(p.id, def.key, it.toString()) }
    }
}
