package app.glasstavern

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import android.app.Activity
import android.view.WindowManager

sealed interface Screen
data class ScChat(val id: String) : Screen
data class ScChar(val id: String) : Screen
data class ScPreset(val id: String) : Screen
data class ScLore(val id: String) : Screen
data class ScProv(val id: String) : Screen
data class ScPers(val id: String) : Screen
data class ScChatSet(val id: String) : Screen
data class ScPreview(val chatId: String) : Screen
data object ScNote : Screen
data object ScStats : Screen
data object ScMsgInfo : Screen
data class ScSummary(val chatId: String) : Screen
data object ScImp : Screen
data object ScLook : Screen
data object ScThemes : Screen
data object ScVault : Screen
data object ScUnlock : Screen
data object ScLockPreview : Screen

class Nav {
    val stack = mutableStateListOf<Screen>()
    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
}

val LocalNav = compositionLocalOf { Nav() }

class MainActivity : ComponentActivity() {
    private val vm: VM get() = (application as App).vm

    private val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyHighRefresh()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent {
            CompositionLocalProvider(LocalVM provides vm, LocalNav provides remember { Nav() }) { Root() }
        }
    }

    /** Экраны 90/120/144 Гц: просим у системы режим с максимальной частотой при том же разрешении (по умолчанию многие приложения остаются на 60). */
    private fun applyHighRefresh() {
        runCatching {
            @Suppress("DEPRECATION")
            val d = windowManager.defaultDisplay
            val cur = d.mode
            val best = d.supportedModes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }.maxByOrNull { it.refreshRate }
            if (best != null) {
                val lp = window.attributes
                lp.preferredDisplayModeId = best.modeId
                if (Build.VERSION.SDK_INT >= 30) lp.preferredRefreshRate = best.refreshRate
                window.attributes = lp
            }
        }
    }

    override fun onResume() { super.onResume(); applyHighRefresh() }

    override fun onStart() { super.onStart(); (application as App).foreground = true; vm.onAppStart() }
    override fun onStop() { (application as App).foreground = false; vm.onAppStop(); super.onStop() }
}

@Composable
fun Root() {
    val vm = LocalVM.current
    val nav = LocalNav.current
    var tab by remember { mutableIntStateOf(0) }
    val top = nav.stack.lastOrNull()
    BackHandler(top != null) { nav.pop() }

    // «без скриншотов и превью в недавних» — только пока включено шифрование и стоит галочка в его настройках
    val act = LocalContext.current as? Activity
    val secure = vm.data.vault.enabled && vm.data.vault.secure
    LaunchedEffect(secure) {
        val w = act?.window ?: return@LaunchedEffect
        if (secure) w.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    // авто-градиент: в чате акценты берутся из аватарки персонажа
    val base = vm.data.look
    val chatChar = (top as? ScChat)?.let { s -> vm.chat(s.id)?.let { vm.character(it.characterId) } }
    val auto = if (base.autoGradient && !base.arch) rememberAutoColors(chatChar?.avatar.orEmpty()) else null
    val tuned = if (auto != null) base.copy(
        accent = auto.first.toArgb().toLong() and 0xFFFFFFFFL,
        accent2 = auto.second.toArgb().toLong() and 0xFFFFFFFFL,
    ) else base
    // секретная тема накладывается поверх, сохранённые настройки пользователя не затираются
    val look = if (tuned.arch) archLook(tuned) else tuned

    AppTheme(look) {
        // вход только по коду: пока пароль не введён, вместо приложения только экран ввода (чаты и настройки даже не рисуются)
        val gated = vm.data.vault.enabled && vm.data.vault.gate && !vm.vaultUnlocked
        Box(Modifier.fillMaxSize()) {
            Backdrop(look)
            if (gated) {
                BackHandler { act?.moveTaskToBack(true) }
                UnlockScreen(onCancel = { act?.moveTaskToBack(true) }, onDone = { })
            } else Box(Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = top,
                    transitionSpec = {
                        (fadeIn(tween(look.ms(260), delayMillis = look.ms(60))) + scaleIn(tween(look.ms(260)), initialScale = 0.96f)) togetherWith
                            fadeOut(tween(look.ms(140)))
                    },
                    label = "screen",
                ) { screen ->
                    // экраны чата: пока чат зашифрован и хранилище заблокировано, вместо него — экран ввода пароля
                    val gateChat = when (screen) {
                        is ScChat -> screen.id
                        is ScChatSet -> screen.id
                        is ScPreview -> screen.chatId
                        is ScSummary -> screen.chatId
                        else -> null
                    }
                    if (gateChat != null && vm.chat(gateChat)?.locked == true) {
                        UnlockScreen(onCancel = { nav.pop() }, onDone = { })
                    } else when (screen) {
                        null -> {
                            val dockTop = look.dockPos == 1
                            Column(Modifier.fillMaxSize()) {
                                if (dockTop) Dock(tab, inset = 2) { tab = it }
                                Box(
                                    Modifier.weight(1f).clipToBounds().then(
                                        if (dockTop) Modifier.consumeWindowInsets(WindowInsets.statusBars).navigationBarsPadding() else Modifier,
                                    ),
                                ) {
                                    AnimatedContent(
                                        targetState = tab,
                                        transitionSpec = {
                                            val dir = if (targetState > initialState) 1 else -1
                                            (fadeIn(tween(look.ms(260), delayMillis = look.ms(50))) +
                                                slideInHorizontally(tween(look.ms(320))) { dir * (it / 5) }) togetherWith
                                                (fadeOut(tween(look.ms(150))) + slideOutHorizontally(tween(look.ms(320))) { -dir * (it / 5) })
                                        },
                                        label = "tab",
                                    ) { t ->
                                        when (t) {
                                            0 -> CharactersTab(nav)
                                            1 -> ChatsTab(nav)
                                            2 -> PromptsTab(nav)
                                            3 -> PluginsTab(nav)
                                            else -> SettingsTab(nav)
                                        }
                                    }
                                }
                                if (!dockTop) Dock(tab, inset = 1) { tab = it }
                            }
                        }
                        is ScChat -> ChatScreen(screen.id, nav) { nav.pop() }
                        is ScChar -> CharacterEditor(screen.id) { nav.pop() }
                        is ScPreset -> PresetEditor(screen.id, nav) { nav.pop() }
                        is ScLore -> LoreEditor(screen.id) { nav.pop() }
                        is ScProv -> ProviderEditor(screen.id) { nav.pop() }
                        is ScPers -> PersonaEditor(screen.id) { nav.pop() }
                        ScLook -> LookEditor { nav.pop() }
                        ScThemes -> ThemesScreen { nav.pop() }
                        ScVault -> VaultScreen(nav) { nav.pop() }
                        ScUnlock -> UnlockScreen(onCancel = { nav.pop() }, onDone = { nav.pop() })
                        ScLockPreview -> LockPreviewScreen { nav.pop() }
                        is ScChatSet -> ChatSettingsScreen(screen.id, nav) { nav.pop() }
                        is ScPreview -> PromptPreviewScreen(screen.chatId) { nav.pop() }
                        ScNote -> GlobalNoteScreen { nav.pop() }
                        ScImp -> ImpersonationScreen { nav.pop() }
                        ScStats -> PluginStatsScreen { nav.pop() }
                        ScMsgInfo -> MsgInfoScreen { nav.pop() }
                        is ScSummary -> SummaryScreen(screen.chatId) { nav.pop() }
                    }
                }
            }
        }
    }
}
