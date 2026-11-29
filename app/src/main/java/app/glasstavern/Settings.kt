package app.glasstavern

import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SettingsTab(nav: Nav) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    val export = rememberExporter("glasstavern-backup.json") { vm.exportAll() }
    val restore = rememberPicker { b ->
        val ok = vm.importAll(String(b, Charsets.UTF_8))
        Toast.makeText(ctx, tr(if (ok) "Импортировано" else "Не удалось прочитать файл"), Toast.LENGTH_SHORT).show()
    }
    var confirmPersonal by remember { mutableStateOf(false) }
    var confirmGlobal by remember { mutableStateOf(false) }
    var panicDialog by remember { mutableStateOf(false) }
    var panicOff by remember { mutableStateOf(false) }
    val exportG = rememberVaultGate(export)
    val restoreG = rememberVaultGate(restore)
    Column(Modifier.fillMaxSize()) {
        TopBar("Настройки")
        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                GButton("Внешний вид и стекло", { nav.push(ScLook) }, Modifier.fillMaxWidth(), primary = true, icon = Icons.Filled.Palette)
            }
            item {
                GButton("Темы оформления", { nav.push(ScThemes) }, Modifier.fillMaxWidth(), icon = Icons.Filled.ColorLens)
            }
            item {
                GButton("Номера и время сообщений", { nav.push(ScMsgInfo) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Schedule)
            }
            item {
                GButton("Шифрование и вход по коду", { nav.push(ScVault) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Lock)
            }
            item {
                GButton("Статистика плагинов", { nav.push(ScStats) }, Modifier.fillMaxWidth(), icon = Icons.Filled.BarChart)
            }
            item {
                SectionTitle("ЯЗЫК")
                ChipRow {
                    listOf("auto" to "Авто", "en" to "English", "ru" to "Русский").forEach { (code, name) ->
                        Chip(name, vm.data.look.lang == code) { vm.update { d -> d.copy(look = d.look.copy(lang = code)) } }
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("ПРОВАЙДЕРЫ ИИ")
                    Spacer(Modifier.weight(1f))
                    IconBtn(Icons.Filled.Add, { val p = Provider(name = tr("Новый провайдер")); vm.update { it.copy(providers = it.providers + p) }; nav.push(ScProv(p.id)) })
                }
            }
            items(vm.data.providers, key = { it.id }) { p ->
                val active = vm.provider.id == p.id
                Glass(Modifier.fillMaxWidth(), onClick = { nav.push(ScProv(p.id)) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(raw(p.name), fontWeight = FontWeight.SemiBold)
                            Text(raw("${p.model} · ${p.baseUrl}"), fontSize = 12.sp, maxLines = 1, color = LocalContentColor.current.copy(alpha = 0.6f))
                        }
                        IconBtn(if (active) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, { vm.update { it.copy(activeProvider = p.id) } })
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("ПЕРСОНЫ (КТО ТЫ)")
                    Spacer(Modifier.weight(1f))
                    IconBtn(Icons.Filled.Add, { val p = Persona(name = tr("Персона ${vm.data.personas.size + 1}")); vm.update { it.copy(personas = it.personas + p) }; nav.push(ScPers(p.id)) })
                }
            }
            items(vm.data.personas, key = { it.id }) { p ->
                val active = vm.persona.id == p.id
                Glass(Modifier.fillMaxWidth(), onClick = { nav.push(ScPers(p.id)) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.shown(), p.avatar, 44.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(raw(p.shown()), fontWeight = FontWeight.SemiBold)
                            Text(if (vm.personaLocked(p)) "Зашифрована" else p.description.let { if (it.isBlank()) "Без описания" else raw(it) }, fontSize = 12.sp, maxLines = 1, color = LocalContentColor.current.copy(alpha = 0.6f))
                        }
                        IconBtn(if (active) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, { vm.update { it.copy(activePersona = p.id) } })
                    }
                }
            }
            item {
                SectionTitle("ДАННЫЕ")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GButton("Бэкап", exportG, Modifier.weight(1f), icon = Icons.Filled.Share)
                    GButton("Восстановить", restoreG, Modifier.weight(1f), icon = Icons.Filled.Add)
                }
                Text("Всё хранится только на телефоне. Ключи API лежат в бэкапе открытым текстом, если не включено «Шифровать API-ключи паролем»: не делись им.", fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp), color = LocalContentColor.current.copy(alpha = 0.55f))
                Text("Зашифрованные чаты и персоны в бэкапе остаются зашифрованными: для них нужен тот же пароль. Пока пароль не введён, бэкап и импорт недоступны.", fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp), color = LocalContentColor.current.copy(alpha = 0.55f))
            }
            item {
                SectionTitle("СБРОС НАСТРОЕК")
                GButton("Сбросить персональные настройки", { confirmPersonal = true }, Modifier.fillMaxWidth(), icon = Icons.Filled.Refresh)
                Text("Персональные: провайдер, модель, параметры и заметка автора, заданные отдельно в чатах и у персонажей. Всё возвращается к общим настройкам. Сообщения и карточки не меняются.", fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp), color = LocalContentColor.current.copy(alpha = 0.55f))
                GButton("Сбросить глобальные настройки", { confirmGlobal = true }, Modifier.fillMaxWidth(), icon = Icons.Filled.Refresh)
                Text("Глобальные: внешний вид и язык, общая заметка автора, имперсонация, номера и время сообщений, настройки плагинов (плагины выключаются, статистика остаётся), параметры запросов у провайдеров. Ключи, чаты, персонажи, персоны, пресеты и шифрование не меняются.", fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp), color = LocalContentColor.current.copy(alpha = 0.55f))
            }
            item {
                SectionTitle("СЕКРЕТНЫЙ КОД СТИРАНИЯ")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GButton(if (vm.data.panic.enabled) "Сменить код" else "Задать код", { panicDialog = true }, Modifier.weight(1f), icon = Icons.Filled.Lock)
                    if (vm.data.panic.enabled) GButton("Убрать код", { panicOff = true }, Modifier.weight(1f), icon = Icons.Filled.Delete)
                }
                Text("Если ввести этот код, все чаты, персоны и персонажи сразу и безвозвратно стираются. Остальное остаётся. Код вводится вместо пароля на экране шифрования (текстовым вводом) или как обычное сообщение в любом чате.", fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp), color = LocalContentColor.current.copy(alpha = 0.55f))
                if (vm.data.panic.enabled) Text("Код задан.", fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp), color = LocalContentColor.current.copy(alpha = 0.55f))
            }
            item {
                SectionTitle("О ПРИЛОЖЕНИИ")
                Text("Версия $APP_VERSION", Modifier.padding(horizontal = 4.dp, vertical = 8.dp), color = LocalContentColor.current.copy(alpha = 0.6f))
            }
        }
    }
    if (confirmPersonal) ConfirmDialog("Сбросить персональные настройки?", "Настройки чатов и персонажей вернутся к общим. Сообщения и карточки не изменятся.", {
        vm.resetPersonal(); confirmPersonal = false
        Toast.makeText(ctx, tr("Персональные настройки сброшены"), Toast.LENGTH_SHORT).show()
    }, { confirmPersonal = false })
    if (confirmGlobal) ConfirmDialog("Сбросить глобальные настройки?", "Внешний вид, язык, общая заметка, имперсонация, настройки плагинов и параметры запросов у провайдеров вернутся к заводским. Ключи, чаты, персонажи и персоны останутся.", {
        vm.resetGlobal(); confirmGlobal = false
        Toast.makeText(ctx, tr("Глобальные настройки сброшены"), Toast.LENGTH_SHORT).show()
    }, { confirmGlobal = false })
    if (panicOff) ConfirmDialog("Убрать секретный код?", "Стирание по коду перестанет работать.", {
        vm.panicClear(); panicOff = false
    }, { panicOff = false })
    if (panicDialog) PanicDialog { panicDialog = false }
}

/** Задание секретного кода стирания. Сам код нигде не сохраняется: на диске остаётся только хэш. */
@Composable
private fun PanicDialog(onDismiss: () -> Unit) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    var c1 by remember { mutableStateOf("") }
    var c2 by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    GAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = panelFill(), tonalElevation = 0.dp,
        title = { Text("Секретный код стирания") },
        text = {
            Column {
                Text("Ввод этого кода сразу и безвозвратно стирает все чаты, персоны и персонажей. Запомни его: посмотреть код потом нельзя. Минимум 4 символа, он должен отличаться от пароля шифрования.", fontSize = 12.sp,
                    modifier = Modifier.padding(bottom = 6.dp), color = LocalContentColor.current.copy(alpha = 0.6f))
                Field("Код", c1, { c1 = it; err = null }, password = true)
                Field("Повтори код", c2, { c2 = it; err = null }, password = true)
                err?.let { Text(it, fontSize = 13.sp, color = Color(0xFFFF5B5B)) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                if (c1 != c2) {
                    err = "Коды не совпадают"
                } else {
                    busy = true
                    vm.panicSet(c1) { r ->
                        busy = false
                        if (r == null) { Toast.makeText(ctx, tr("Секретный код сохранён"), Toast.LENGTH_SHORT).show(); onDismiss() } else err = r
                    }
                }
            }) { Text(if (busy) "Подождите…" else "Сохранить") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Отмена") } },
    )
}
