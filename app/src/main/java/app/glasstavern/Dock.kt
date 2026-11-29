package app.glasstavern

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class DockItem(val label: String, val icon: ImageVector)

private val DOCK_ITEMS = listOf(
    DockItem("Персонажи", Icons.Filled.Face),
    DockItem("Чаты", Icons.Filled.ChatBubble),
    DockItem("Промпты", Icons.Filled.Tune),
    DockItem("Плагины", Icons.Filled.Extension),
    DockItem("Настройки", Icons.Filled.Settings),
)

/** Длительность анимации с учётом пользовательской скорости. */
fun Look.ms(base: Int): Int = (base / animSpeed.coerceIn(0.25f, 4f)).toInt().coerceAtLeast(1)

/**
 * Док: капсула/панель с плавно «переезжающим» индикатором активной вкладки,
 * пружинным масштабом иконки и подписью, выезжающей у активной вкладки.
 * inset: 0 — без отступа, 1 — под навигационную панель (снизу), 2 — под статус-бар (сверху).
 */
@Composable
fun Dock(selected: Int, inset: Int = 1, onSelect: (Int) -> Unit) {
    val look = LocalLook.current
    val n = DOCK_ITEMS.size
    val scale = look.dockScale.coerceIn(0.7f, 1.4f)
    val speed = look.animSpeed.coerceIn(0.25f, 4f)
    val compact = look.barCompact
    val pad = 5.dp
    val itemH = 54.dp * scale
    val outer = when (inset) {
        1 -> Modifier.navigationBarsPadding()
        2 -> Modifier.statusBarsPadding()
        else -> Modifier
    }
    BoxWithConstraints(
        outer.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        val full = maxWidth
        val total: Dp = if (compact) { val w = 66.dp * scale * n + pad * 2; if (w < full) w else full } else full
        val itemW = (total - pad * 2) / n
        val corner = if (compact) (itemH.value / 2f + 5f).dp else (look.corner + 6).dp
        val itemCorner = if (compact) (itemH.value / 2f).dp else (look.corner + 2).dp
        val x by animateDpAsState(itemW * selected, spring(dampingRatio = 0.72f, stiffness = 320f * speed), label = "dockX")
        val accent = Color(look.accent)
        val accent2 = Color(look.accent2)

        Box(Modifier.width(total).glass(corner = corner, alpha = look.dockAlpha).padding(pad)) {
            Box(Modifier.fillMaxWidth().height(itemH)) {
                if (look.dockIndicator == 1) {
                    Box(
                        Modifier.align(Alignment.TopStart).offset(x = x + itemW * 0.2f).width(itemW * 0.6f).height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Brush.horizontalGradient(listOf(accent, accent2))),
                    )
                } else {
                    Box(
                        Modifier.offset(x = x).width(itemW).fillMaxHeight()
                            .drawBehind {
                                drawRect(Brush.radialGradient(listOf(accent.copy(alpha = 0.28f), Color.Transparent), radius = size.maxDimension * 0.85f))
                            }
                            .glass(corner = itemCorner, alpha = 0.34f, tint = accent),
                    )
                }
                Row(Modifier.fillMaxSize()) {
                    DOCK_ITEMS.forEachIndexed { i, item ->
                        DockTab(item, i == selected, itemW, itemCorner, scale, speed, look) { onSelect(i) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DockTab(item: DockItem, sel: Boolean, w: Dp, corner: Dp, scale: Float, speed: Float, look: Look, onClick: () -> Unit) {
    val iconScale by animateFloatAsState(if (sel) 1.16f else 1f, spring(Spring.DampingRatioMediumBouncy, 380f * speed), label = "iconScale")
    val lift by animateDpAsState(if (sel) (-1).dp else 0.dp, tween(look.ms(220)), label = "lift")
    val base = LocalContentColor.current
    val tint by animateColorAsState(if (sel) base else base.copy(alpha = 0.6f), tween(look.ms(220)), label = "tint")
    val showLabel = look.barLabels || sel
    val label = if (look.arch) tr(item.label).lowercase() else tr(item.label)
    Column(
        Modifier.width(w).fillMaxHeight().clip(RoundedCornerShape(corner))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            item.icon, null,
            Modifier.size(22.dp * scale).offset(y = lift).graphicsLayer { scaleX = iconScale; scaleY = iconScale },
            tint = tint,
        )
        AnimatedVisibility(
            showLabel,
            enter = fadeIn(tween(look.ms(200))) + expandVertically(tween(look.ms(200))),
            exit = fadeOut(tween(look.ms(120))) + shrinkVertically(tween(look.ms(160))),
        ) {
            androidx.compose.material3.Text(
                label, Modifier.padding(top = 2.dp), fontSize = (10f * scale).sp, maxLines = 1, softWrap = false, color = tint,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}
