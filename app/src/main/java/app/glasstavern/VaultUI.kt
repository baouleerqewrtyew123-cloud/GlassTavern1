package app.glasstavern

import android.widget.Toast
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val FAINT_ALPHA = 0.6f
private val RED_V = Color(0xFFFF5B5B)
private val GREEN_V = Color(0xFF3DDC84)

@Composable
private fun VHint(t: String) = Text(t, fontSize = 12.sp, color = LocalContentColor.current.copy(alpha = FAINT_ALPHA), modifier = Modifier.padding(vertical = 4.dp))

/**
 * Импорт и экспорт данных заперты, пока включено шифрование и пароль не введён: вместо действия — экран ввода пароля.
 * Оборачивай им каждую кнопку, которая читает или отдаёт данные приложения (бэкап, карточки, плагины).
 */
@Composable
fun rememberVaultGate(action: () -> Unit): () -> Unit {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    val nav = LocalNav.current
    val a = rememberUpdatedState(action)
    return {
        if (vm.dataLocked) {
            Toast.makeText(ctx, tr("Импорт и экспорт доступны только после ввода пароля"), Toast.LENGTH_SHORT).show()
            nav.push(ScUnlock)
        } else a.value()
    }
}

// ====================================================================== экран ввода пароля

/** Тактильный отклик: 0 — нажатие клавиши, 1 — отказ, 2 — подтверждение. */
private fun haptic(view: View, kind: Int) {
    val c = when (kind) {
        1 -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        2 -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
        else -> HapticFeedbackConstants.KEYBOARD_TAP
    }
    runCatching { view.performHapticFeedback(c) }
}

/**
 * Экран ввода пароля. Цифровая клавиатура или текст, свой фон с затемнением и размытием.
 * Анимации: северное сияние в цвет акцента, кольца-волны от точек при каждом нажатии, точки с «пружиной» и свечением,
 * волна по точкам во время проверки. Неверный пароль: красная вспышка по краям, тряска, красные точки и крестик.
 * Верный: зелёная ударная волна, волна по точкам, зелёная галочка и плавное исчезновение.
 * Используется и для предпросмотра (там onSubmit сам решает, что показать).
 */
@Composable
fun LockScreen(
    cfg: VaultCfg, name: String, avatar: String, busy: Boolean, error: String?, errorTick: Int,
    onSubmit: (String) -> Unit, onCancel: () -> Unit, onForgot: (() -> Unit)? = null, success: Boolean = false,
) {
    val look = LocalLook.current
    val view = LocalView.current
    val canPin = cfg.pinLen > 0
    var textMode by remember(cfg.input, canPin) { mutableStateOf(cfg.input == Vault.TEXT || !canPin) }
    var pin by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var showErr by remember { mutableStateOf(false) }
    var pressTick by remember { mutableIntStateOf(0) }
    val shake = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }
    val ok = remember { Animatable(0f) }
    val ring = remember { Animatable(1f) }
    val pop = remember { Animatable(1f) }
    val phase = when { success -> 2; showErr -> 1; else -> 0 }

    val bg = rememberImg(cfg.bg, 1400)
    val fg = if (bg != null || look.dark) Color.White else textColor(look)
    val accent = Color(look.accent)
    val tone by animateColorAsState(when (phase) { 1 -> RED_V; 2 -> GREEN_V; else -> accent }, tween(300), label = "tone")
    val tone2 by animateColorAsState(when (phase) { 1 -> RED_V; 2 -> GREEN_V; else -> Color(look.accent2) }, tween(300), label = "tone2")
    val msgColor by animateColorAsState(when (phase) { 1 -> Color(0xFFFF8A8A); 2 -> Color(0xFF7CF0AE); else -> fg.copy(alpha = 0.75f) }, tween(250), label = "msg")
    val dots = if (cfg.pinLen in 1..12) cfg.pinLen else maxOf(6, pin.length)

    val inf = rememberInfiniteTransition(label = "lock")
    val drift by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Reverse), label = "drift")
    val wave by inf.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "wave")

    // неверный пароль: красная вспышка, пружинная тряска; через 0,7 с ввод очищается и можно пробовать снова
    LaunchedEffect(errorTick) {
        if (errorTick == 0) return@LaunchedEffect
        showErr = true
        haptic(view, 1)
        launch { flash.snapTo(1f); flash.animateTo(0f, tween(1000)) }
        launch { shake.snapTo(34f); shake.animateTo(0f, spring(dampingRatio = 0.22f, stiffness = 380f)) }
        delay(700)
        pin = ""; text = ""
        showErr = false
    }
    // верный пароль: ударная волна
    LaunchedEffect(success) {
        if (success) { haptic(view, 2); ok.snapTo(0f); ok.animateTo(1f, tween(1000, easing = FastOutSlowInEasing)) } else ok.snapTo(0f)
    }
    LaunchedEffect(pressTick) { if (pressTick > 0) { ring.snapTo(0f); ring.animateTo(1f, tween(600, easing = LinearOutSlowInEasing)) } }
    LaunchedEffect(phase) { if (phase != 0) { pop.snapTo(0.55f); pop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 380f)) } }

    fun canType() = !busy && !showErr && !success
    fun press(k: String) {
        if (!canType() || pin.length >= 64) return
        pin += k; pressTick++; haptic(view, 0)
        if (cfg.pinLen > 0 && pin.length == cfg.pinLen) onSubmit(pin)
    }
    fun sendText() { if (text.isNotEmpty() && canType()) onSubmit(text) }

    Box(Modifier.fillMaxSize()) {
        if (bg != null) {
            Image(bg, null, Modifier.fillMaxSize().blur(cfg.bgBlur.dp, BlurredEdgeTreatment.Unbounded), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = cfg.bgDim)))
        }
        // северное сияние: два мягких пятна плывут по экрану, цвет следует за состоянием
        Canvas(Modifier.fillMaxSize()) {
            val a = 0.30f + 0.25f * ok.value + 0.20f * flash.value
            drawRect(Brush.radialGradient(listOf(tone.copy(alpha = a), tone.copy(alpha = 0f)), Offset(size.width * (0.2f + 0.6f * drift), size.height * 0.25f), size.width * 0.9f))
            drawRect(Brush.radialGradient(listOf(tone2.copy(alpha = a * 0.8f), tone2.copy(alpha = 0f)), Offset(size.width * (0.8f - 0.6f * drift), size.height * 0.8f), size.width * 0.8f))
        }
        Column(
            Modifier.fillMaxSize()
                .graphicsLayer {
                    translationX = shake.value.dp.toPx()
                    val s = 1f + 0.06f * ok.value
                    scaleX = s; scaleY = s
                    alpha = 1f - 2f * maxOf(0f, ok.value - 0.8f)
                }
                .statusBarsPadding().navigationBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(36.dp))
            Box(
                Modifier.graphicsLayer {
                    val b = 1f + 0.012f * sin(wave) + 0.10f * sin(PI.toFloat() * ok.value.coerceIn(0f, 1f))
                    scaleX = b; scaleY = b
                },
                contentAlignment = Alignment.Center,
            ) {
                if (cfg.showIdentity) {
                    Avatar(name, avatar, 104.dp, ring = tone.copy(alpha = if (phase == 0) 0.4f else 0.95f))
                    StatusBadge(phase, 34.dp, Modifier.align(Alignment.BottomEnd).graphicsLayer { scaleX = pop.value; scaleY = pop.value })
                } else {
                    StatusBadge(phase, 72.dp, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value })
                }
            }
            Spacer(Modifier.height(12.dp))
            if (cfg.showIdentity) Text(raw(name), fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = fg)
            else Text("Чаты зашифрованы", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = fg)
            Spacer(Modifier.height(8.dp))
            val msg = when {
                success -> "Доступ разрешён"
                busy -> "Проверка пароля…"
                showErr && error != null -> error
                else -> "Введите пароль"
            }
            Crossfade(msg, label = "msg") { m -> Text(m, fontSize = 16.sp, color = msgColor, fontWeight = if (phase != 0) FontWeight.SemiBold else FontWeight.Normal) }
            Spacer(Modifier.height(24.dp))

            if (!textMode) {
                Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
                    // кольца-волны от точек при каждом нажатии
                    Canvas(Modifier.fillMaxSize()) {
                        if (ring.value < 1f) {
                            val r = (24.dp + 90.dp * ring.value).toPx()
                            drawCircle(tone.copy(alpha = 0.55f * (1f - ring.value)), r, center, style = Stroke(2.dp.toPx()))
                            drawCircle(tone.copy(alpha = 0.18f * (1f - ring.value)), r * 0.7f, center)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        repeat(dots) { i -> PinDot(i < pin.length, i, fg, accent, phase, busy, wave, ok.value) }
                    }
                }
                Spacer(Modifier.height(32.dp))
                var idx = 1
                listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")).forEach { r ->
                    Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) { r.forEach { k -> PinKey(k, idx++, fg, accent) { press(k) } } }
                    Spacer(Modifier.height(16.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(78.dp).clip(CircleShape).clickable(onClick = onCancel), contentAlignment = Alignment.Center) {
                        Text("ОТМЕНА", fontSize = 13.sp, color = fg.copy(alpha = 0.85f), fontWeight = FontWeight.Medium)
                    }
                    PinKey("0", 10, fg, accent) { press("0") }
                    Box(Modifier.size(78.dp).clip(CircleShape).clickable { if (canType() && pin.isNotEmpty()) { pin = pin.dropLast(1); haptic(view, 0) } }, contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.Backspace, null, Modifier.size(30.dp), tint = fg.copy(alpha = 0.9f))
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    "Ввести пароль текстом",
                    Modifier.clip(RoundedCornerShape(12.dp)).clickable { textMode = true; pin = "" }.padding(12.dp),
                    color = fg.copy(alpha = 0.85f), fontWeight = FontWeight.Medium,
                )
            } else {
                val border by animateColorAsState(when (phase) { 1 -> RED_V; 2 -> GREEN_V; else -> fg.copy(alpha = 0.55f) }, tween(250), label = "border")
                OutlinedTextField(
                    value = text, onValueChange = { if (canType()) { text = it; pressTick++ } }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { sendText() }),
                    trailingIcon = { IconBtn(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, { show = !show }, tint = fg.copy(alpha = 0.85f)) },
                    shape = RoundedCornerShape(50),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = fg, unfocusedTextColor = fg,
                        focusedContainerColor = if (phase == 0) fg.copy(alpha = 0.12f) else border.copy(alpha = 0.18f),
                        unfocusedContainerColor = if (phase == 0) fg.copy(alpha = 0.10f) else border.copy(alpha = 0.18f),
                        focusedBorderColor = border, unfocusedBorderColor = if (phase == 0) fg.copy(alpha = 0.28f) else border, cursorColor = fg,
                    ),
                )
                // под полем — полоска-волна: бежит при вводе, краснеет или зеленеет по результату
                Canvas(Modifier.fillMaxWidth().height(6.dp).padding(horizontal = 24.dp, vertical = 2.dp)) {
                    val w = size.width * (if (phase != 0) 1f else if (busy) (0.35f + 0.65f * (sin(wave) + 1f) / 2f) else (1f - ring.value).coerceIn(0f, 1f))
                    drawRoundRect(tone.copy(alpha = 0.9f), Offset((size.width - w) / 2f, 0f), androidx.compose.ui.geometry.Size(w, size.height), androidx.compose.ui.geometry.CornerRadius(size.height / 2f))
                }
                Spacer(Modifier.height(12.dp))
                GButton(if (busy) "Проверка пароля…" else "Разблокировать", { sendText() }, Modifier.fillMaxWidth(), primary = true, icon = Icons.Filled.LockOpen)
                Spacer(Modifier.height(12.dp))
                Text("Отмена", Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onCancel).padding(12.dp), color = fg.copy(alpha = 0.85f), fontWeight = FontWeight.Medium)
                if (canPin) Text(
                    "Цифровая клавиатура",
                    Modifier.clip(RoundedCornerShape(12.dp)).clickable { textMode = false; text = "" }.padding(12.dp),
                    color = fg.copy(alpha = 0.85f), fontWeight = FontWeight.Medium,
                )
            }
            if (onForgot != null) {
                Spacer(Modifier.height(8.dp))
                Text("Забыли пароль?", Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onForgot).padding(10.dp), fontSize = 12.sp, color = fg.copy(alpha = 0.55f))
            }
            Spacer(Modifier.height(16.dp))
        }
        // поверх всего: красная вспышка по краям и зелёная ударная волна от аватара
        Canvas(Modifier.fillMaxSize()) {
            if (flash.value > 0f) {
                drawRect(Brush.radialGradient(listOf(RED_V.copy(alpha = 0f), RED_V.copy(alpha = 0.55f * flash.value)), center, hypot(size.width, size.height) * 0.6f))
            }
            if (ok.value > 0f) {
                val c = Offset(size.width / 2f, size.height * 0.30f)
                val r = ok.value * hypot(size.width, size.height) * 0.85f
                drawCircle(GREEN_V.copy(alpha = (1f - ok.value) * 0.30f), r, c)
                drawCircle(GREEN_V.copy(alpha = (1f - ok.value) * 0.90f), r, c, style = Stroke(6.dp.toPx()))
                drawCircle(GREEN_V.copy(alpha = (1f - ok.value) * 0.50f), r * 0.65f, c, style = Stroke(3.dp.toPx()))
            }
        }
    }
}

/** Значок состояния: замок → крестик (ошибка) → галочка (успех). */
@Composable
private fun StatusBadge(phase: Int, size: Dp, modifier: Modifier = Modifier) {
    val bgc by animateColorAsState(when (phase) { 1 -> RED_V; 2 -> GREEN_V; else -> Color(0xFF2B2D3A) }, tween(250), label = "badge")
    Box(modifier.size(size).clip(CircleShape).background(bgc).border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape), contentAlignment = Alignment.Center) {
        Crossfade(phase, label = "badgeIcon") { p ->
            Icon(when (p) { 1 -> Icons.Filled.Close; 2 -> Icons.Filled.Check; else -> Icons.Filled.Lock }, null, Modifier.size(size * 0.55f), tint = Color.White)
        }
    }
}

/** Точка пароля: пружинное появление, свечение, волна при проверке и при успехе, красный цвет при ошибке. */
@Composable
private fun PinDot(filled: Boolean, index: Int, fg: Color, accent: Color, phase: Int, busy: Boolean, wave: Float, ok: Float) {
    val f by animateFloatAsState(if (filled) 1f else 0f, spring(dampingRatio = 0.35f, stiffness = 500f), label = "dot")
    val col by animateColorAsState(when (phase) { 1 -> RED_V; 2 -> GREEN_V; else -> fg }, tween(200), label = "dotc")
    Canvas(Modifier.size(16.dp)) {
        val r = 6.dp.toPx()
        var extra = 0f
        if (busy && phase == 0) extra = 0.35f * (sin(wave - index * 0.7f) + 1f) / 2f
        if (phase == 2) extra = 0.9f * sin(PI.toFloat() * (ok * 1.8f - index * 0.12f).coerceIn(0f, 1f))
        val k = 1f + extra * 0.5f
        drawCircle(col.copy(alpha = if (phase == 0) 0.40f else 0.75f), r * k, center, style = Stroke(1.5.dp.toPx()))
        val fc = f.coerceIn(0f, 1f)
        if (f > 0.01f) {
            drawCircle((if (phase == 0) accent else col).copy(alpha = 0.30f * fc), r * 1.6f * k * f.coerceAtLeast(0f), center)
            drawCircle(col, r * f.coerceAtLeast(0f) * k, center)
        }
    }
}

/** Клавиша: полупрозрачный круг, при нажатии «проседает» и вспыхивает акцентом; при показе экрана выезжает по очереди. */
@Composable
private fun PinKey(k: String, index: Int, fg: Color, accent: Color, onClick: () -> Unit) {
    var down by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    val cb = rememberUpdatedState(onClick)   // pointerInput(Unit) живёт долго: без этого нажатие вызвало бы устаревший обработчик
    LaunchedEffect(Unit) { delay(index * 35L); shown = true }
    val sc by animateFloatAsState(if (!shown) 0.4f else if (down) 0.86f else 1f, spring(dampingRatio = 0.5f, stiffness = 520f), label = "keysc")
    val glow by animateFloatAsState(if (down) 1f else 0f, tween(if (down) 40 else 380), label = "keyglow")
    val appear by animateFloatAsState(if (shown) 1f else 0f, tween(260), label = "keyap")
    Box(
        Modifier.size(78.dp)
            .graphicsLayer { scaleX = sc; scaleY = sc; alpha = appear }
            .clip(CircleShape).background(fg.copy(alpha = 0.14f)).background(accent.copy(alpha = glow * 0.55f))
            .border(1.dp, fg.copy(alpha = 0.20f + 0.4f * glow), CircleShape)
            .pointerInput(Unit) { detectTapGestures(onPress = { down = true; tryAwaitRelease(); down = false }, onTap = { cb.value() }) },
        contentAlignment = Alignment.Center,
    ) { Text(k, fontSize = 30.sp, color = fg) }
}

/** Разблокировка хранилища: используется как экран-заслон вместо закрытого чата и как отдельный экран (ScUnlock). */
@Composable
fun UnlockScreen(onCancel: () -> Unit, onDone: () -> Unit) {
    val vm = LocalVM.current
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var success by remember { mutableStateOf(false) }
    val p = vm.persona
    LockScreen(
        vm.data.vault, p.name, p.avatar, vm.vaultBusy, error, tick,
        onSubmit = { pw ->
            error = null
            // применение разблокировки откладывается на 1,1 с: экран успевает показать зелёную анимацию
            vm.vaultUnlock(pw, onVerified = { success = true }, holdMs = 1100L) { ok -> if (ok) { onDone() } else { error = "Неверный пароль"; tick++ } }
        },
        onCancel = onCancel,
        success = success,
    )
}

/** Предпросмотр: первая попытка показывает «неверно», вторая — «верно», дальше по кругу. */
@Composable
fun LockPreviewScreen(onBack: () -> Unit) {
    val vm = LocalVM.current
    val p = vm.persona
    val scope = rememberCoroutineScope()
    var tries by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var success by remember { mutableStateOf(false) }
    LockScreen(
        vm.data.vault, p.name, p.avatar, busy, if (tick > 0 && !success) "Неверный пароль" else null, tick,
        onSubmit = {
            if (busy || success) return@LockScreen
            scope.launch {
                busy = true
                delay(900)
                busy = false
                tries++
                if (tries % 2 == 1) tick++ else { success = true; delay(1500); success = false }
            }
        },
        onCancel = onBack,
        success = success,
    )
}

// ====================================================================== настройки шифрования

@Composable
fun VaultScreen(nav: Nav, onBack: () -> Unit) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    val v = vm.data.vault
    val unlocked = vm.vaultUnlocked
    fun setV(f: (VaultCfg) -> VaultCfg) = vm.update { d -> d.copy(vault = f(d.vault)) }
    var setup by remember { mutableStateOf(false) }
    var changePw by remember { mutableStateOf(false) }
    var confirmOff by remember { mutableStateOf(false) }
    val pickBg = rememberPicker("image/*") { b -> setV { it.copy(bg = vm.store.saveImage(scaledBytes(b, 1600, png = false), "jpg")) } }
    val p = vm.persona

    Page("Шифрование и вход по коду", onBack) {
        Glass(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (v.enabled && unlocked) Icons.Filled.LockOpen else Icons.Filled.Lock, null, Modifier.size(34.dp), tint = Color(LocalLook.current.accent))
                Column(Modifier.padding(start = 12.dp)) {
                    Text("AES-256-GCM", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text("Ключ 256 бит из пароля: PBKDF2-HMAC-SHA256, 600 000 итераций. Пароль и ключ на диск не записываются.", fontSize = 12.sp,
                        color = LocalContentColor.current.copy(alpha = FAINT_ALPHA))
                }
            }
        }
        VHint("Шифруется содержимое чатов: название, сообщения, варианты ответов, заметка автора, сводка. Карточки персонажей и персон, вложенные картинки и данные плагинов не шифруются. Забытый пароль восстановить нельзя.")

        if (!v.enabled) {
            GButton("Включить шифрование", { setup = true }, Modifier.fillMaxWidth().padding(top = 6.dp), primary = true, icon = Icons.Filled.Lock)
            VHint("Один пароль работает для трёх независимых вещей: шифрование чатов, шифрование API-ключей и вход в приложение только по коду. Включай любые по отдельности: после создания пароля область чатов можно оставить пустой.")
        } else {
            // --- состояние
            SectionTitle("СОСТОЯНИЕ")
            if (unlocked) {
                Text("Разблокировано", fontWeight = FontWeight.Medium)
                GButton("Заблокировать сейчас", {
                    if (!vm.vaultLock()) Toast.makeText(ctx, tr("Заблокируется, когда закончится генерация"), Toast.LENGTH_LONG).show()
                }, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Filled.Lock)
            } else {
                Text("Заблокировано", fontWeight = FontWeight.Medium)
                GButton("Разблокировать", { nav.push(ScUnlock) }, Modifier.fillMaxWidth().padding(top = 6.dp), primary = true, icon = Icons.Filled.LockOpen)
            }

            // --- вход по коду и ключи (независимо от чатов)
            SectionTitle("ВХОД И API-КЛЮЧИ")
            GSwitch("Входить в приложение только по коду", v.gate) { on ->
                if (unlocked) vm.vaultSetGate(on) else Toast.makeText(ctx, tr("Сначала разблокируй шифрование"), Toast.LENGTH_SHORT).show()
            }
            VHint("Пока код не введён, видно только экран ввода пароля: чаты, персонажи и настройки не открываются. Срабатывает при запуске и после автоблокировки (см. ниже).")
            GSwitch("Шифровать API-ключи паролем", v.encKeys) { on ->
                if (unlocked) vm.vaultSetEncKeys(on) else Toast.makeText(ctx, tr("Сначала разблокируй шифрование"), Toast.LENGTH_SHORT).show()
            }
            VHint("Ключи и дополнительные заголовки провайдеров хранятся и попадают в бэкап зашифрованными этим паролем (AES-256-GCM). Пока пароль не введён, ключи недоступны и запросы к модели не отправляются.")

            // --- что шифровать
            if (unlocked) {
                SectionTitle("ЧТО ШИФРОВАТЬ")
                VHint("Чат шифруется, если выбрана его персона, его персонаж или сам чат. Новые чаты этих персон и персонажей шифруются сразу.")
                Text("Персоны", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                vm.data.personas.forEach { ps ->
                    ScopeRow(ps.name, null, ps.avatar, ps.id in v.personas, true) { vm.vaultSetScope("persona", ps.id, it) }
                }
                Text("Персонажи", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                if (vm.data.characters.isEmpty()) VHint("Персонажей пока нет.")
                vm.data.characters.forEach { c ->
                    ScopeRow(c.name, null, c.avatar, c.id in v.characters, true) { vm.vaultSetScope("character", c.id, it) }
                }
                Text("Чаты по выбору", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                if (vm.data.chats.isEmpty()) VHint("Чатов пока нет.")
                vm.data.chats.sortedByDescending { it.updated }.forEach { c ->
                    val ch = vm.character(c.characterId)
                    val covered = c.personaId in v.personas || c.characterId in v.characters
                    val title = (ch?.name ?: "?") + (c.title.takeIf { it.isNotBlank() && it != ch?.name && it != "Чат" && it != "Chat" }?.let { " · $it" } ?: "")
                    ScopeRow(title, if (covered) "Уже шифруется через персону или персонажа" else null, ch?.avatar.orEmpty(), covered || c.id in v.chats, !covered) {
                        vm.vaultSetScope("chat", c.id, it)
                    }
                }
            }

            // --- экран ввода пароля
            SectionTitle("ЭКРАН ВВОДА ПАРОЛЯ")
            Text("Способ ввода пароля", fontSize = 14.sp)
            ChipRow {
                Chip("Текст", v.input == Vault.TEXT) { setV { it.copy(input = Vault.TEXT) } }
                Chip("Цифровая клавиатура", v.input == Vault.PIN) {
                    if (v.pinLen > 0) setV { it.copy(input = Vault.PIN) }
                    else Toast.makeText(ctx, tr("Пароль содержит не только цифры"), Toast.LENGTH_SHORT).show()
                }
            }
            Text("Минимальная длина пароля", fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Icons.Filled.Remove, { setV { it.copy(minLen = (it.minLen - 1).coerceAtLeast(4)) } })
                Box(Modifier.width(72.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, LocalContentColor.current.copy(alpha = 0.3f), RoundedCornerShape(10.dp)).padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Text(v.minLen.toString(), fontSize = 18.sp)
                }
                IconBtn(Icons.Filled.Add, { setV { it.copy(minLen = (it.minLen + 1).coerceAtMost(32)) } })
                Text(if (v.input == Vault.PIN) "цифр" else "символов", Modifier.padding(start = 12.dp), color = LocalContentColor.current.copy(alpha = FAINT_ALPHA))
            }
            VHint("Короткий пароль легко подобрать — для важных чатов лучше 6 и больше. Правило действует для нового пароля.")
            GSwitch("Показывать аватар и имя активной персоны", v.showIdentity) { on -> setV { it.copy(showIdentity = on) } }

            Text("Фон экрана ввода пароля", fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            LockThumb(v, p.name, p.avatar)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                GButton("Заменить", pickBg, Modifier.weight(1f), icon = Icons.Filled.Image)
                if (v.bg.isNotBlank()) GButton("Убрать", { setV { it.copy(bg = "") } }, Modifier.weight(1f))
            }
            if (v.bg.isNotBlank()) {
                GSlider("Затемнение", v.bgDim, 0f..0.9f, { x -> setV { it.copy(bgDim = x) } }, { "${(it * 100).toInt()}%" })
                GSlider("Размытие", v.bgBlur.toFloat(), 0f..40f, { x -> setV { it.copy(bgBlur = x.toInt()) } }, { it.toInt().toString() })
            }
            GButton("Предпросмотр экрана ввода", { nav.push(ScLockPreview) }, Modifier.fillMaxWidth().padding(top = 6.dp), icon = Icons.Filled.Visibility)
            VHint("В предпросмотре первая попытка показывает анимацию ошибки, вторая — успеха. Ничего не разблокируется.")

            // --- автоблокировка
            SectionTitle("АВТОБЛОКИРОВКА")
            ChipRow {
                listOf(0 to "Сразу", 30 to "30 с", 60 to "1 мин", 300 to "5 мин", 900 to "15 мин", -1 to "Только вручную").forEach { (sec, label) ->
                    Chip(label, v.autoLockSec == sec) { setV { it.copy(autoLockSec = sec) } }
                }
            }
            VHint("Блокировка срабатывает, когда приложение свёрнуто дольше выбранного времени. «Сразу» блокирует и при выборе файла из чата. Во время генерации блокировка откладывается до её конца.")
            GSwitch("Без скриншотов и превью в «недавних»", v.secure) { on -> setV { it.copy(secure = on) } }

            // --- пароль и выключение
            if (unlocked) {
                SectionTitle("ПАРОЛЬ")
                GButton("Сменить пароль", { changePw = true }, Modifier.fillMaxWidth(), icon = Icons.Filled.Key)
                GButton("Отключить шифрование", { confirmOff = true }, Modifier.fillMaxWidth().padding(top = 8.dp), icon = Icons.Filled.LockOpen)
            }
        }
    }

    if (setup) PasswordDialog(false, v) { setup = false }
    if (changePw) PasswordDialog(true, v) { changePw = false }
    if (confirmOff) ConfirmDialog(
        "Отключить шифрование?",
        "Все чаты снова будут храниться открытым текстом. Пароль перестанет действовать.",
        { vm.vaultDisable(); confirmOff = false }, { confirmOff = false },
    )
}

@Composable
private fun ScopeRow(title: String, sub: String?, avatar: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(title, avatar, 36.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(raw(title), maxLines = 1, fontSize = 14.sp)
            if (sub != null) Text(sub, fontSize = 11.sp, color = LocalContentColor.current.copy(alpha = 0.5f))
        }
        Switch(checked, { if (enabled) onChange(it) }, enabled = enabled)
    }
}

/** Миниатюра экрана ввода: фон, затемнение, размытие, аватар и точки. */
@Composable
private fun LockThumb(v: VaultCfg, name: String, avatar: String) {
    val look = LocalLook.current
    val bg = rememberImg(v.bg, 800)
    val fg = if (bg != null || look.dark) Color.White else textColor(look)
    Box(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(24.dp)).border(1.dp, LocalContentColor.current.copy(alpha = 0.15f), RoundedCornerShape(24.dp))) {
        if (bg != null) {
            Image(bg, null, Modifier.fillMaxSize().blur((v.bgBlur / 2).dp, BlurredEdgeTreatment.Unbounded), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = v.bgDim)))
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            if (v.showIdentity) Avatar(name, avatar, 60.dp, ring = fg.copy(alpha = 0.4f)) else Icon(Icons.Filled.Lock, null, Modifier.size(40.dp), tint = fg)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(if (v.pinLen in 1..12) v.pinLen else 4) { Box(Modifier.size(8.dp).clip(CircleShape).background(fg.copy(alpha = 0.7f))) }
            }
        }
    }
}

/** Создание пароля (включение) и смена пароля. Пароль нигде не сохраняется: в памяти остаётся только ключ. */
@Composable
private fun PasswordDialog(change: Boolean, cfg: VaultCfg, onDismiss: () -> Unit) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    var input by remember { mutableStateOf(cfg.input) }
    var old by remember { mutableStateOf("") }
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    val busy = vm.vaultBusy
    fun filt(s: String) = if (input == Vault.PIN) s.filter { it in '0'..'9' } else s

    GAlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = panelFill(), tonalElevation = 0.dp,
        title = { Text(if (change) "Сменить пароль" else "Пароль для шифрования") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (!change) VHint("Без пароля зашифрованные чаты не открыть никак: восстановления нет. Запомни его или запиши в надёжном месте.")
                ChipRow {
                    Chip("Цифровой (PIN)", input == Vault.PIN) { input = Vault.PIN; p1 = ""; p2 = ""; err = null }
                    Chip("Текстовый", input == Vault.TEXT) { input = Vault.TEXT; err = null }
                }
                if (change) Field("Текущий пароль", old, { old = it; err = null }, password = true)
                Field(if (change) "Новый пароль" else "Пароль", p1, { p1 = filt(it); err = null }, password = true, number = input == Vault.PIN)
                Field("Повтори пароль", p2, { p2 = filt(it); err = null }, password = true, number = input == Vault.PIN)
                VHint(tr("Минимальная длина: ${cfg.minLen}"))
                err?.let { Text(it, fontSize = 13.sp, color = RED_V) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                val e = Vault.validate(p1, input, cfg.minLen) ?: (if (p1 != p2) "Пароли не совпадают" else null)
                    ?: (if (vm.panicMayMatch(p1) && vm.panicClash(p1)) "Пароль совпадает с секретным кодом стирания" else null)
                if (e != null) {
                    err = e
                } else if (change) {
                    vm.vaultChangePassword(old, p1, input) { r ->
                        if (r == null) { Toast.makeText(ctx, tr("Пароль изменён"), Toast.LENGTH_SHORT).show(); onDismiss() } else { err = r }
                    }
                } else {
                    vm.vaultEnable(p1, input, cfg.minLen) { ok ->
                        if (ok) { Toast.makeText(ctx, tr("Шифрование включено"), Toast.LENGTH_SHORT).show(); onDismiss() } else { err = "Не удалось включить шифрование" }
                    }
                }
            }) { Text(if (busy) "Подождите…" else if (change) "Сменить" else "Включить") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Отмена") } },
    )
}

// ====================================================================== переключатели в редакторах и настройках чата

/** Переключатель «шифровать чаты этой персоны / этого персонажа» в редакторе. Скрыт, пока шифрование не включено. */
@Composable
fun ProtectSwitch(kind: String, id: String, label: String) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    val v = vm.data.vault
    if (!v.enabled) return
    val on = if (kind == "persona") id in v.personas else id in v.characters
    SectionTitle("ШИФРОВАНИЕ")
    GSwitch(label, on) {
        if (vm.vaultUnlocked) vm.vaultSetScope(kind, id, it)
        else Toast.makeText(ctx, tr("Сначала разблокируй шифрование"), Toast.LENGTH_SHORT).show()
    }
}

/** Блок «Шифрование» в настройках чата. */
@Composable
fun ChatProtectBlock(chat: Chat, nav: Nav) {
    val vm = LocalVM.current
    val ctx = LocalContext.current
    val v = vm.data.vault
    SectionTitle("ШИФРОВАНИЕ")
    if (!v.enabled) {
        GButton("Настроить шифрование чатов", { nav.push(ScVault) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Lock)
        return
    }
    val covered = chat.personaId in v.personas || chat.characterId in v.characters
    GSwitch("Зашифровать этот чат", covered || chat.id in v.chats) {
        if (covered) Toast.makeText(ctx, tr("Чат уже шифруется через персону или персонажа"), Toast.LENGTH_SHORT).show()
        else if (vm.vaultUnlocked) vm.vaultSetScope("chat", chat.id, it)
        else Toast.makeText(ctx, tr("Сначала разблокируй шифрование"), Toast.LENGTH_SHORT).show()
    }
    if (covered) VHint("Чат шифруется, потому что выбрана его персона или персонаж.")
    GButton("Заблокировать сейчас", {
        if (!vm.vaultLock()) Toast.makeText(ctx, tr("Заблокируется, когда закончится генерация"), Toast.LENGTH_LONG).show()
    }, Modifier.fillMaxWidth().padding(top = 4.dp), icon = Icons.Filled.Lock)
}
