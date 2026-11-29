package app.glasstavern

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Лист «Плагины» рядом с полем ввода: заметки и вход в сводку истории. Монетка и «Сделка с дьяволом» открываются
 * своими кнопками рядом с отправкой (см. ComposerToolButtons). Выключенные плагины здесь не появляются.
 */
@Composable
fun ChatPluginSheet(chatId: String, onSummary: () -> Unit, onDismiss: () -> Unit) {
    val vm = LocalVM.current
    val notesOn = vm.pluginEnabled(NotesPlugin.ID)
    val storyOn = vm.pluginEnabled(StoryPlugin.ID)
    Sheet(onDismiss) {
        Column(Modifier.heightIn(max = 620.dp).verticalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 8.dp)) {
            if (!notesOn && !storyOn) {
                Text("Плагины «Заметки» и «Сводка истории» выключены. Включи их на вкладке «Плагины».", Modifier.padding(horizontal = 10.dp, vertical = 16.dp),
                    fontSize = 13.sp, color = LocalContentColor.current.copy(alpha = 0.7f))
            }
            if (storyOn) ActionRow(Icons.Filled.Description, "Сводка истории") { onDismiss(); onSummary() }
            if (notesOn) Column(Modifier.padding(horizontal = 10.dp)) { NotesPicker(chatId) }
        }
    }
}

/**
 * Строка над полем ввода: что будет отправлено вместе со следующим сообщением (заметки, результат монетки, сделка).
 * Только включённые плагины и только свежие результаты (не старше PluginPending.TTL_MS).
 */
@Composable
fun PendingPluginsRow(chatId: String, onNotes: () -> Unit, onCoin: () -> Unit, onDevil: () -> Unit) {
    val vm = LocalVM.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(chatId) { while (true) { delay(15_000); now = System.currentTimeMillis() } }
    val n = if (vm.pluginEnabled(NotesPlugin.ID)) PluginPending.notes[chatId].orEmpty().size else 0
    val coin = if (vm.pluginEnabled(CoinPlugin.ID)) PluginPending.coinFor(chatId, now) else null
    val devil = if (vm.pluginEnabled(DevilPlugin.ID)) PluginPending.devilFor(chatId, now) else null
    if (n == 0 && coin == null && devil == null) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (n > 0) Chip(tr("Заметки") + ": " + n, true, onNotes)
        if (coin != null) Chip(tr(if (coin.heads) "Орёл" else "Решка") + " · OOC", true, onCoin)
        if (devil != null) Chip(tr("Сделка") + " · " + tr(DevilLogic.CAT_NAME[devil.category] ?: "Свои"), true, onDevil)
        IconBtn(Icons.Filled.Close, { PluginPending.clearChat(chatId) }, size = 32.dp)
    }
}
