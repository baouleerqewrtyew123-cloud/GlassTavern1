package app.glasstavern

import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Выбор файла; возвращает функцию «открыть диалог». */
@Composable
fun rememberPicker(mime: String = "*/*", onBytes: (ByteArray) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val cb = rememberUpdatedState(onBytes)
    val l = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val b = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (b != null) cb.value(b)
        }
    }
    return { l.launch(mime) }
}

/** Выбор одного или нескольких файлов вместе с именем файла. */
@Composable
fun rememberPickerNamed(mime: String, multiple: Boolean = false, onFile: (ByteArray, String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val cb = rememberUpdatedState(onFile)
    fun handle(uri: Uri) {
        val bytes = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull() ?: return
        val name = runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "file"
        cb.value(bytes, name)
    }
    val single = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) handle(uri) }
    val multi = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris -> uris.forEach { handle(it) } }
    return { if (multiple) multi.launch(mime) else single.launch(mime) }
}

/** Сохранение текста в файл через системный диалог. */
@Composable
fun rememberExporter(fileName: String, mime: String = "application/json", produce: () -> String): () -> Unit {
    val ctx = LocalContext.current
    val p = rememberUpdatedState(produce)
    val l = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mime)) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(p.value().toByteArray()) }
            Toast.makeText(ctx, tr("Сохранено"), Toast.LENGTH_SHORT).show()
        }
    }
    return { l.launch(fileName) }
}

/** Чаты в порядке дерева: корни по свежести, под каждым его ветки. Возвращает (чат, глубина). */
fun chatTree(chats: List<Chat>): List<Pair<Chat, Int>> {
    val ids = chats.map { it.id }.toSet()
    val byParent = chats.groupBy { if (it.parentId in ids) it.parentId else "" }
    val out = ArrayList<Pair<Chat, Int>>()
    fun walk(parent: String, depth: Int, newestFirst: Boolean) {
        val kids = byParent[parent].orEmpty().let { if (newestFirst) it.sortedByDescending { c -> c.updated } else it.sortedBy { c -> c.updated } }
        for (k in kids) { out.add(k to depth); walk(k.id, depth + 1, false) }
    }
    walk("", 0, true)
    return out
}

private val Semi = FontWeight.SemiBold

/** Новый чат; если он должен быть зашифрован, а хранилище заблокировано — сначала экран ввода пароля (чат не создаётся открытым). */
fun openNewChat(vm: VM, nav: Nav, characterId: String) {
    if (!vm.canCreateChat(characterId)) nav.push(ScUnlock) else nav.push(ScChat(vm.newChat(characterId)))
}

@Composable
fun CharactersTab(nav: Nav) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    val pick = rememberPicker { bytes ->
        val n = vm.importCard(bytes)
        Toast.makeText(ctx, if (n != null) tr("Импортирован: $n") else tr("Не удалось прочитать карточку"), Toast.LENGTH_SHORT).show()
    }
    val pickG = rememberVaultGate(pick)
    Column(Modifier.fillMaxSize()) {
        TopBar("Персонажи") {
            IconBtn(Icons.Filled.Add, { val c = Character(name = tr("Новый персонаж")); vm.saveCharacter(c); nav.push(ScChar(c.id)) })
        }
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            GButton("Импорт карточки (PNG/JSON)", pickG, Modifier.weight(1f), icon = Icons.Filled.Add)
        }
        if (vm.data.characters.isEmpty()) {
            Text("Пока пусто. Создай персонажа (+) или импортируй карточку из SillyTavern / chub.ai.",
                Modifier.padding(24.dp), color = LocalContentColor.current.copy(alpha = 0.7f))
        }
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(vm.data.characters, key = { it.id }) { c ->
                Glass(Modifier.fillMaxWidth(), onClick = {
                    val last = vm.data.chats.filter { it.characterId == c.id }.maxByOrNull { it.updated }
                    if (last != null) nav.push(ScChat(last.id)) else openNewChat(vm, nav, c.id)
                }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(c.name, c.avatar, 56.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(raw(c.name), fontWeight = Semi, fontSize = 17.sp, maxLines = 1)
                            Text(c.description.ifBlank { c.creatorNotes }.let { if (it.isBlank()) "Без описания" else raw(it) }, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = LocalContentColor.current.copy(alpha = 0.65f))
                        }
                        IconBtn(Icons.Filled.Add, { openNewChat(vm, nav, c.id) })
                        IconBtn(Icons.Filled.Edit, { nav.push(ScChar(c.id)) })
                    }
                }
            }
        }
    }
}

@Composable
fun ChatsTab(nav: Nav) {
    val vm = LocalVM.current
    val fmt = remember { SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()) }
    // группируем по персонажам, внутри — дерево веток
    val groups = vm.data.chats.groupBy { it.characterId }.entries.sortedByDescending { e -> e.value.maxOf { it.updated } }
    val ctx = LocalContext.current
    var choose by remember { mutableStateOf<STChat.Parsed?>(null) }
    fun finish(p: STChat.Parsed, characterId: String) {
        val id = vm.importChat(p, characterId)
        if (id.isNotBlank()) { Toast.makeText(ctx, tr("Чат импортирован"), Toast.LENGTH_SHORT).show(); nav.push(ScChat(id)) }
        else if (!vm.canCreateChat(characterId)) nav.push(ScUnlock)
        else Toast.makeText(ctx, tr("Не удалось импортировать чат"), Toast.LENGTH_SHORT).show()
    }
    val pick = rememberPicker { bytes ->
        val p = STChat.parse(bytes)
        if (p == null) Toast.makeText(ctx, tr("Не удалось прочитать чат"), Toast.LENGTH_SHORT).show()
        else if (vm.data.characters.isEmpty()) Toast.makeText(ctx, tr("Сначала создай или импортируй персонажа"), Toast.LENGTH_LONG).show()
        else {
            // персонаж с именем из файла — единственный: чат добавляется к нему сразу, иначе спрашиваем
            val same = vm.data.characters.filter { it.name.trim().equals(p.charName.trim(), ignoreCase = true) }
            if (same.size == 1) finish(p, same[0].id) else choose = p
        }
    }
    val pickG = rememberVaultGate(pick)
    Column(Modifier.fillMaxSize()) {
        TopBar("Чаты")
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            GButton("Импорт чата (SillyTavern)", pickG, Modifier.weight(1f), icon = Icons.Filled.Add)
        }
        if (vm.data.chats.isEmpty()) {
            Text("Чатов нет. Выбери персонажа на вкладке «Персонажи».", Modifier.padding(24.dp),
                color = LocalContentColor.current.copy(alpha = 0.7f))
        }
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEach { (charId, chats) ->
                val ch = vm.character(charId)
                items(chatTree(chats), key = { it.first.id }) { (chat, depth) ->
                    Glass(Modifier.fillMaxWidth().padding(start = (depth * 20).dp), onClick = { nav.push(ScChat(chat.id)) }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (depth > 0) Icon(Icons.Filled.CallSplit, null, Modifier.padding(end = 10.dp).size(18.dp), tint = LocalContentColor.current.copy(alpha = 0.6f))
                            else Avatar(ch?.name ?: "?", ch?.avatar ?: "", 46.dp, Modifier.padding(end = 12.dp))
                            Column(Modifier.weight(1f)) {
                                if (chat.locked) {
                                    Text(raw(ch?.name ?: "?"), fontWeight = Semi, maxLines = 1)
                                    Text("🔒 Зашифрованный чат", maxLines = 1, fontSize = 13.sp, color = LocalContentColor.current.copy(alpha = 0.65f))
                                    Text(raw(fmt.format(Date(chat.updated))), fontSize = 11.sp, color = LocalContentColor.current.copy(alpha = 0.45f))
                                } else {
                                    Text(raw(if (depth == 0) (ch?.name ?: chat.title) else chat.title), fontWeight = Semi, maxLines = 1)
                                    Text(raw(chat.messages.lastOrNull()?.text.orEmpty().ifBlank { "…" }), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        fontSize = 13.sp, color = LocalContentColor.current.copy(alpha = 0.65f))
                                    Text("${chat.messages.size} сообщ. · ${fmt.format(Date(chat.updated))}", fontSize = 11.sp,
                                        color = LocalContentColor.current.copy(alpha = 0.45f))
                                }
                            }
                            IconBtn(Icons.Filled.Delete, { vm.deleteChat(chat.id) })
                        }
                    }
                }
            }
        }
    }
    choose?.let { p ->
        val same = vm.data.characters.filter { it.name.trim().equals(p.charName.trim(), ignoreCase = true) }
        val list = same.ifEmpty { vm.data.characters }
        GAlertDialog(
            onDismissRequest = { choose = null },
            containerColor = panelFill(), tonalElevation = 0.dp,
            title = { Text("К какому персонажу добавить чат?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (p.charName.isNotBlank()) Text(raw("SillyTavern: ${p.charName}"), fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp),
                        color = LocalContentColor.current.copy(alpha = 0.6f))
                    list.forEach { c ->
                        Row(Modifier.fillMaxWidth().clickable { choose = null; finish(p, c.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(c.name, c.avatar, 40.dp)
                            Text(raw(c.name), Modifier.padding(start = 12.dp), fontWeight = Semi, maxLines = 1)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { choose = null }) { Text("Отмена") } },
        )
    }
}
