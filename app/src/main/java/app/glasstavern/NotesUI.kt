package app.glasstavern

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val FAINT: Color @Composable get() = LocalContentColor.current.copy(alpha = 0.6f)

/** Панель плагина в менеджере плагинов: счётчики и вход в управление заметками. Общие настройки рисует менеджер. */
@Composable
fun NotesPanel() {
    val vm = LocalVM.current
    var open by remember { mutableStateOf(false) }
    val used = vm.data.plugins[NotesPlugin.ID]?.uses ?: 0
    Column {
        SectionTitle("Заметки")
        Text(tr("Всего") + ": " + vm.data.notes.size + " · " + tr("Использований") + ": " + used, fontSize = 12.sp, color = FAINT)
        OrphanNotesCard()
        GButton("Управление заметками", { open = true }, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Filled.Edit)
    }
    if (open) NotesManager { open = false }
}

/** Полноэкранное управление: поиск, категории, создание, правка, удаление. */
@Composable
fun NotesManager(onClose: () -> Unit) {
    val vm = LocalVM.current
    var q by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<NoteItem?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<NoteItem?>(null) }
    val notes = vm.data.notes
    val cats = notes.map { it.category.trim() }.filter { it.isNotEmpty() }.distinct().sortedBy { it.lowercase() }
    // выбранная категория могла исчезнуть после правки или удаления
    val activeCat = cat?.takeIf { it in cats }
    val shown = notes
        .filter { n -> activeCat == null || n.category.trim() == activeCat }
        .filter { n -> q.isBlank() || n.title.contains(q, true) || n.text.contains(q, true) || n.category.contains(q, true) }
        .sortedByDescending { it.updated }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                TopBar("Заметки", onClose) { IconBtn(Icons.Filled.Add, { creating = true }) }
                Column(Modifier.padding(horizontal = 12.dp)) {
                    if (notes.isNotEmpty()) Field("Поиск", q, { q = it })
                    if (cats.isNotEmpty()) ChipRow {
                        Chip("Все", activeCat == null) { cat = null }
                        cats.forEach { c -> Chip(raw(c), activeCat == c) { cat = c } }
                    }
                }
                if (shown.isEmpty()) {
                    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(if (notes.isEmpty()) "Заметок пока нет" else "Ничего не найдено", fontWeight = FontWeight.SemiBold)
                        if (notes.isEmpty()) {
                            Text("Заметка — готовый текст (факт, стиль, напоминание), который можно отправить ИИ вместе с сообщением.",
                                fontSize = 12.sp, color = FAINT, modifier = Modifier.padding(vertical = 8.dp))
                            GButton("Создать заметку", { creating = true }, icon = Icons.Filled.Add, primary = true)
                        }
                    }
                } else LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(shown, key = { it.id }) { n -> NoteCard(n, { editing = n }, { deleting = n }) }
                }
            }
        }
    }
    if (creating) NoteEditorDialog(null, cats, { vm.saveNote(it); creating = false }, { creating = false })
    editing?.let { n -> NoteEditorDialog(n, cats, { vm.saveNote(it); editing = null }, { editing = null }) }
    deleting?.let { n ->
        ConfirmDialog("Удалить заметку?", "Заметка будет удалена безвозвратно.", { vm.deleteNote(n.id); deleting = null }, { deleting = null })
    }
}

@Composable
private fun NoteCard(n: NoteItem, onEdit: () -> Unit, onDelete: () -> Unit) {
    val vm = LocalVM.current
    Glass(Modifier.fillMaxWidth(), onClick = onEdit) {
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(raw(n.label().ifBlank { "—" }), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(raw(n.text.trim()), fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, color = LocalContentColor.current.copy(alpha = 0.8f))
                val scope = if (n.characterIds.isEmpty()) tr("Для всех персонажей")
                else tr("Персонажи") + ": " + n.characterIds.joinToString(", ") { vm.character(it)?.name ?: tr("(удалён)") }
                val meta = (if (n.category.isNotBlank()) n.category.trim() + " · " else "") + scope
                Text(raw(meta), fontSize = 11.sp, color = FAINT, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            IconBtn(Icons.Filled.Delete, onDelete, tint = Color(0xFFFF5B5B))
        }
    }
}

/** Создание и правка заметки. Текст заметки обязателен; название и категория — нет. */
@Composable
fun NoteEditorDialog(initial: NoteItem?, categories: List<String>, onSave: (NoteItem) -> Unit, onDismiss: () -> Unit) {
    val vm = LocalVM.current
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var text by remember { mutableStateOf(initial?.text.orEmpty()) }
    var cat by remember { mutableStateOf(initial?.category.orEmpty()) }
    var chars by remember { mutableStateOf(initial?.characterIds.orEmpty()) }
    var err by remember { mutableStateOf(false) }
    GAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = panelFill(), tonalElevation = 0.dp,
        title = { Text(if (initial == null) "Новая заметка" else "Редактирование заметки") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Field("Название (необязательно)", title, { title = it })
                Field("Текст заметки", text, { text = it; err = false }, lines = 5, maxLines = 12)
                if (err) Text("Текст заметки не может быть пустым", color = Color(0xFFFF5B5B), fontSize = 12.sp)
                Field("Категория (необязательно)", cat, { cat = it })
                if (categories.isNotEmpty()) ChipRow {
                    categories.forEach { c -> Chip(raw(c), cat.trim() == c) { cat = if (cat.trim() == c) "" else c } }
                }
                SectionTitle("Доступна")
                ChipRow {
                    Chip("Всем персонажам", chars.isEmpty()) { chars = emptyList() }
                    vm.data.characters.forEach { c -> Chip(raw(c.name), c.id in chars) { chars = if (c.id in chars) chars - c.id else chars + c.id } }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (text.isBlank()) err = true
                else onSave((initial ?: NoteItem()).copy(title = title.trim(), text = text.trim(), category = cat.trim(), characterIds = chars, updated = System.currentTimeMillis()))
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Выбор заметок перед отправкой (вкладка в листе плагинов чата). */
@Composable
fun NotesPicker(chatId: String) {
    val vm = LocalVM.current
    val chat = vm.chat(chatId) ?: return
    val avail = vm.data.notes.filter { it.availableFor(chat.characterId) }
    val cats = avail.map { it.category.trim() }.filter { it.isNotEmpty() }.distinct().sortedBy { it.lowercase() }
    var cat by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<NoteItem?>(null) }
    val activeCat = cat?.takeIf { it in cats }
    val sel = PluginPending.notes[chatId].orEmpty()
    val chosen = NotesPlugin.selected(vm, chat.characterId, sel)
    val preview = if (chosen.isEmpty()) "" else NotesPlugin.render(vm, chosen)

    fun toggle(id: String) {
        PluginPending.notes[chatId] = if (id in sel) sel.filter { it != id } else (sel + id).distinct()
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Заметки для этого сообщения", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
        IconBtn(Icons.Filled.Add, { creating = true })
    }
    Text("Они уйдут ИИ как отдельный блок контекста. Твой текст не меняется.", fontSize = 12.sp, color = FAINT)
    if (cats.isNotEmpty()) ChipRow {
        Chip("Все", activeCat == null) { cat = null }
        cats.forEach { c -> Chip(raw(c), activeCat == c) { cat = c } }
    }
    val list = avail.filter { activeCat == null || it.category.trim() == activeCat }.sortedByDescending { it.updated }
    if (avail.isEmpty()) {
        Text("Для этого персонажа заметок нет. Создай новую кнопкой «+» или в менеджере плагинов.", fontSize = 13.sp, color = FAINT,
            modifier = Modifier.padding(vertical = 16.dp))
    }
    list.forEach { n ->
        val on = n.id in sel
        Row(
            Modifier.fillMaxWidth().clickable { toggle(n.id) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(on, { toggle(n.id) })
            Column(Modifier.weight(1f)) {
                Text(raw(n.label().ifBlank { "—" }), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(raw(n.text.trim()), fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = FAINT)
            }
            IconBtn(Icons.Filled.Edit, { editing = n }, size = 36.dp)
        }
    }
    if (chosen.isNotEmpty()) {
        SectionTitle("Предпросмотр")
        Glass(Modifier.fillMaxWidth()) {
            Text(raw(preview), Modifier.padding(10.dp), fontSize = 12.sp)
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Выбрано") + ": " + chosen.size + " · ~" + Tok.est(preview) + " " + tr("ток."), Modifier.weight(1f), fontSize = 12.sp, color = FAINT)
            TextButton(onClick = { PluginPending.notes.remove(chatId) }) { Text("Снять выбор") }
        }
    }
    if (creating) NoteEditorDialog(null, cats, { vm.saveNote(it); creating = false }, { creating = false })
    editing?.let { n -> NoteEditorDialog(n, cats, { vm.saveNote(it); editing = null }, { editing = null }) }
}
