package app.glasstavern

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Поверхность для листов и диалогов: плоская в «Минимализме», стеклянная в «Liquid Glass». */
@Composable
fun Modifier.sheetSurface(): Modifier {
    val look = LocalLook.current
    val shape = RoundedCornerShape(26.dp)
    val bg = panelFill()   // полупрозрачная заливка по ползунку «прозрачность стекла», а не глухой цвет
    val img = rememberImg(look.sheetBg, 900)
    val base = this.clip(shape).background(bg).let { m ->
        // своя картинка плашек: поверх заливки, непрозрачность — тот же ползунок, затемнение — отдельный
        if (img != null) m.paint(BitmapPainter(img), sizeToIntrinsics = false, contentScale = ContentScale.Crop, alpha = look.sheetAlpha.coerceIn(0.3f, 1f))
            .background(Color.Black.copy(alpha = look.sheetBgDim.coerceIn(0f, 0.9f)))
        else m
    }
    return if (look.minimal()) base.border(1.dp, textColor(look).copy(alpha = 0.10f), shape)
    else base.glass(26.dp, 0.08f)
}

/** Тема внутри плашки: если пользователь поставил светлый цвет или картинку, текст и поля подстраиваются под неё, а не под тему приложения. */
@Composable
fun PanelTheme(content: @Composable () -> Unit) {
    val look = LocalLook.current
    val dark = when {
        look.sheetBg.isNotBlank() -> true
        look.sheetColor != 0L -> Color(look.sheetColor).luminance() < 0.5f
        else -> look.dark
    }
    if (dark == look.dark) content()
    else {
        val l2 = look.copy(dark = dark)
        CompositionLocalProvider(LocalLook provides l2, LocalContentColor provides textColor(l2), content = content)
    }
}

/** Диалог на нашей плашке (цвет, картинка, прозрачность настраиваются). Параметры как у AlertDialog; containerColor и tonalElevation игнорируются. */
@Composable
fun GAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    containerColor: Color = Color.Unspecified,
    tonalElevation: androidx.compose.ui.unit.Dp = 0.dp,
) {
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PanelTheme {
            Column(modifier.padding(horizontal = 24.dp).widthIn(max = 380.dp).fillMaxWidth().sheetSurface().padding(24.dp)) {
                if (title != null) {
                    ProvideTextStyle(MaterialTheme.typography.headlineSmall) { title() }
                    Spacer(Modifier.height(16.dp))
                }
                if (text != null) {
                    Box(Modifier.weight(1f, fill = false)) { ProvideTextStyle(MaterialTheme.typography.bodyMedium) { text() } }
                    Spacer(Modifier.height(20.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        contentColor = LocalContentColor.current,
        dragHandle = null,
        scrimColor = Color.Black.copy(alpha = 0.45f),
        tonalElevation = 0.dp,
    ) {
        PanelTheme {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp).padding(bottom = 10.dp).navigationBarsPadding()
                    .sheetSurface().padding(vertical = 8.dp),
                content = content,
            )
        }
    }
}

@Composable
fun ActionRow(icon: ImageVector, text: String, danger: Boolean = false, onClick: () -> Unit) {
    val c = if (danger) Color(0xFFFF5B5B) else LocalContentColor.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        Text(text, color = c, fontSize = 15.sp)
    }
}

@Composable
fun MessageMenu(
    m: Message, who: String, isLast: Boolean,
    onDismiss: () -> Unit, onEdit: () -> Unit, onCopy: () -> Unit, onBranch: () -> Unit, onSelect: () -> Unit,
    onDelete: () -> Unit, onRegen: () -> Unit,
) {
    Sheet(onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(raw(who), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color(LocalLook.current.accent))
            Text(m.text.let { if (it.isBlank()) "(вложение)" else raw(it) }, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp,
                color = LocalContentColor.current.copy(alpha = 0.6f))
        }
        HorizontalDivider(color = LocalContentColor.current.copy(alpha = 0.08f))
        ActionRow(Icons.Filled.Edit, "Редактировать", onClick = onEdit)
        ActionRow(Icons.Filled.ContentCopy, "Копировать", onClick = onCopy)
        ActionRow(Icons.Filled.CallSplit, "Новая ветка отсюда", onClick = onBranch)
        if (isLast && m.role == "assistant") ActionRow(Icons.Filled.Refresh, "Перегенерировать", onClick = onRegen)
        ActionRow(Icons.Filled.CheckCircle, "Выбрать сообщения", onClick = onSelect)
        HorizontalDivider(color = LocalContentColor.current.copy(alpha = 0.08f))
        ActionRow(Icons.Filled.Delete, "Удалить…", danger = true, onClick = onDelete)
    }
}

/**
 * Удаление: режим (только это / это и N выше / это и N ниже) и число N ползунком или быстрыми значениями.
 * [index] — позиция сообщения, [total] — всего сообщений. [onDelete] получает позиции сообщений, которые будут удалены.
 */
@Composable
fun DeleteSheet(total: Int, index: Int, onDismiss: () -> Unit, onDelete: (List<Int>) -> Unit) {
    var mode by remember { mutableIntStateOf(0) }
    var n by remember { mutableIntStateOf(10) }
    val room = if (mode == 1) index else (total - 1 - index)
    val cnt = n.coerceIn(1, maxOf(1, room))
    val range: List<Int> = when {
        mode == 1 -> ((index - cnt).coerceAtLeast(0)..index).toList()
        mode == 2 -> (index..(index + cnt).coerceAtMost(total - 1)).toList()
        else -> listOf(index)
    }
    Sheet(onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text("Что удалить", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            ChipRow {
                Chip("Только это", mode == 0) { mode = 0 }
                Chip("Это и выше", mode == 1) { mode = 1 }
                Chip("Это и ниже", mode == 2) { mode = 2 }
            }
            if (mode != 0) {
                if (room <= 0) Text("В эту сторону сообщений нет", fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = 0.6f))
                else {
                    GSlider("Сколько ещё", cnt.toFloat(), 1f..maxOf(2f, room.toFloat()), { n = it.toInt() }, { "${it.toInt()}" })
                    ChipRow {
                        listOf(5, 10, 20, 30, 50).filter { it < room }.forEach { v -> Chip("$v", cnt == v) { n = v } }
                        Chip("Все", cnt >= room) { n = room }
                    }
                }
            }
            Text("Будет удалено: ${range.size}", Modifier.padding(top = 8.dp), fontSize = 13.sp, color = Color(0xFFFF5B5B))
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GButton("Отмена", onDismiss, Modifier.weight(1f))
                GButton("Удалить", { onDelete(range) }, Modifier.weight(1f), primary = true, icon = Icons.Filled.Delete)
            }
        }
    }
}

/** Полноэкранный редактор сообщения с панелью быстрой разметки. */
@Composable
fun EditorDialog(
    title: String, initial: String, canSwipe: Boolean,
    onSave: (String) -> Unit, onSaveSwipe: (String) -> Unit, onDismiss: () -> Unit,
) {
    val look = LocalLook.current
    var tf by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    fun wrap(pre: String, post: String) {
        val a = tf.selection.min
        val b = tf.selection.max
        val t = tf.text
        val nt = t.substring(0, a) + pre + t.substring(a, b) + post + t.substring(b)
        tf = TextFieldValue(nt, if (a == b) TextRange(a + pre.length) else TextRange(a + pre.length, b + pre.length))
    }
    fun insert(s: String) {
        val a = tf.selection.min
        val t = tf.text
        tf = TextFieldValue(t.substring(0, a) + s + t.substring(tf.selection.max), TextRange(a + s.length))
    }
    val tc = textColor(look)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).systemBarsPadding().imePadding().padding(12.dp)) {
            Column(Modifier.fillMaxSize().sheetSurface().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Редактирование", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                        Text(raw(title), fontSize = 12.sp, color = tc.copy(alpha = 0.6f))
                    }
                    IconBtn(Icons.Filled.Close, onDismiss)
                }
                // кнопки применения сверху: до них легко дотянуться большим пальцем, клавиатура их не закрывает
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GButton("Отмена", onDismiss, Modifier.weight(1f))
                    if (canSwipe) GButton("Как вариант", { onSaveSwipe(tf.text) }, Modifier.weight(1f))
                    GButton("Сохранить", { onSave(tf.text) }, Modifier.weight(1f), primary = true)
                }
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("*действие*", false) { wrap("*", "*") }
                    Chip("\"речь\"", false) { wrap("\"", "\"") }
                    Chip("**жирный**", false) { wrap("**", "**") }
                    Chip("(мысли)", false) { wrap("(", ")") }
                    Chip("…", false) { insert("…") }
                    Chip("↺ сбросить", false) { tf = TextFieldValue(initial, TextRange(initial.length)) }
                }
                OutlinedTextField(
                    value = tf, onValueChange = { tf = it },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    shape = RoundedCornerShape((look.corner * 0.7f).dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = tc, unfocusedTextColor = tc,
                        focusedBorderColor = Color(look.accent), unfocusedBorderColor = tc.copy(alpha = 0.2f),
                        focusedContainerColor = tc.copy(alpha = 0.04f), unfocusedContainerColor = tc.copy(alpha = 0.03f),
                        cursorColor = Color(look.accent),
                    ),
                )
                Text("${tf.text.length} симв. · ${tf.text.split(Regex("\\s+")).count { it.isNotBlank() }} слов", fontSize = 11.sp,
                    modifier = Modifier.padding(top = 6.dp), color = tc.copy(alpha = 0.5f))
            }
        }
    }
}

/** Список чатов персонажа в виде дерева веток. */
@Composable
fun BranchSheet(chatId: String, onOpen: (String) -> Unit, onNewBranchFromLast: () -> Unit, onNewChat: () -> Unit, onDismiss: () -> Unit) {
    val vm = LocalVM.current
    val look = LocalLook.current
    val cur = vm.chat(chatId) ?: return
    val list = chatTree(vm.data.chats.filter { it.characterId == cur.characterId })
    var rename by remember { mutableStateOf<Chat?>(null) }
    var del by remember { mutableStateOf<Chat?>(null) }
    Sheet(onDismiss) {
        Text("Ветки и чаты", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
            list.forEach { (c, depth) ->
                val on = c.id == chatId
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(c.id) }
                        .background(if (on) Color(look.accent).copy(alpha = 0.16f) else Color.Transparent)
                        .padding(start = (18 + depth * 18).dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (depth > 0) Icons.Filled.CallSplit else Icons.Filled.ChatBubble, null, Modifier.size(18.dp),
                        tint = if (on) Color(look.accent) else LocalContentColor.current.copy(alpha = 0.6f))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(if (c.locked) "🔒 Зашифрованный чат" else raw(c.title), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                        if (!c.locked) Text("${c.messages.size} сообщ." + if (c.branchFrom > 0) " · от сообщения ${c.branchFrom}" else "", fontSize = 11.sp,
                            color = LocalContentColor.current.copy(alpha = 0.5f))
                    }
                    if (!c.locked) IconBtn(Icons.Filled.Edit, { rename = c }, size = 36.dp)
                    if (!on) IconBtn(Icons.Filled.Delete, { del = c }, size = 36.dp)
                }
            }
        }
        HorizontalDivider(color = LocalContentColor.current.copy(alpha = 0.08f))
        ActionRow(Icons.Filled.CallSplit, "Ветка от последнего сообщения", onClick = onNewBranchFromLast)
        ActionRow(Icons.Filled.Add, "Новый чат с этим персонажем", onClick = onNewChat)
    }
    rename?.let { c ->
        var t by remember(c.id) { mutableStateOf(c.title) }
        GAlertDialog(
            onDismissRequest = { rename = null }, title = { Text("Название") },
            containerColor = panelFill(), tonalElevation = 0.dp,
            text = { Field("Название чата", t, { t = it }) },
            confirmButton = { TextButton({ vm.renameChat(c.id, t); rename = null }) { Text("Сохранить") } },
            dismissButton = { TextButton({ rename = null }) { Text("Отмена") } },
        )
    }
    del?.let { c -> ConfirmDialog("Удалить этот чат?", raw(c.title) + "\n" + tr("Его ветки перейдут к родителю."), { vm.deleteChat(c.id); del = null }, { del = null }) }
}

// ------------------------------------------------------------------ вложения

@Composable
fun AttachmentsView(list: List<Attachment>, onImage: (String) -> Unit) {
    val look = LocalLook.current
    list.forEach { a ->
        if (a.kind == "image") {
            val img = rememberImg(a.file, 512)
            Box(Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.15f)).clickable { onImage(a.file) }) {
                if (img != null) Image(img, a.name, Modifier.widthIn(max = 240.dp).heightIn(max = 220.dp), contentScale = ContentScale.Fit)
                else Spacer(Modifier.size(120.dp))
            }
        } else {
            Row(
                Modifier.padding(bottom = 6.dp).clip(RoundedCornerShape(10.dp)).background(LocalContentColor.current.copy(alpha = 0.08f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.AttachFile, null, Modifier.size(16.dp), tint = Color(look.accent))
                Spacer(Modifier.width(6.dp))
                Text(raw(a.name), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun PendingRow(list: List<Attachment>, onRemove: (Attachment) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { a ->
            Box {
                if (a.kind == "image") {
                    val img = rememberImg(a.file, 160)
                    Box(Modifier.size(60.dp).clip(RoundedCornerShape(12.dp)).background(Color.Gray.copy(alpha = 0.3f))) {
                        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    }
                } else {
                    Row(
                        Modifier.height(60.dp).clip(RoundedCornerShape(12.dp)).background(LocalContentColor.current.copy(alpha = 0.08f)).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.AttachFile, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(raw(a.name), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 120.dp))
                    }
                }
                Box(
                    Modifier.align(Alignment.TopEnd).size(20.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(Color.Black.copy(alpha = 0.7f)).clickable { onRemove(a) },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.Close, null, Modifier.size(12.dp), tint = Color.White) }
            }
        }
    }
}

@Composable
fun ImageViewer(file: String, onDismiss: () -> Unit) {
    val img = rememberImg(file, 1600)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.92f)).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
            if (img != null) Image(img, null, Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
        }
    }
}
