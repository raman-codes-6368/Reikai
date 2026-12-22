package com.raman.coverflix.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.ListStatus
import com.raman.coverflix.data.Title
import com.raman.coverflix.ui.glass.backdrops.LayerBackdrop
import com.raman.coverflix.ui.glass.drawBackdrop
import com.raman.coverflix.ui.glass.effects.blur
import com.raman.coverflix.ui.glass.effects.colorControls

private val MenuShape = RoundedCornerShape(28.dp)
private val MenuFill = Color(0xFF1C1C1E)

/**
 * The frosted panel shared by drop-down menus, dialogs and sheets: blurs only what sits behind [shape].
 * Without a [backdrop] (no blur on this phone) it is solid.
 */
internal fun Modifier.menuGlass(backdrop: LayerBackdrop?, shape: Shape): Modifier =
    then(
        if (backdrop != null) Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = { colorControls(saturation = 1.8f); blur(24.dp.toPx() * 0.25f) },
            highlight = null,
            shadow = null,
            onDrawSurface = { drawRect(MenuFill.copy(alpha = 0.62f)) },
            backdropScale = 0.25f
        ) else Modifier.background(MenuFill)
    )
        .clip(shape)
        .border(0.5.dp, Color.White.copy(alpha = 0.12f), shape)

/**
 * A compact glass menu that drops from [anchor] (where the finger went down), styled after BitChord's menus:
 * frosted panel, faint rim, content that scales out of the pressed point. Without a [backdrop] (no blur on this
 * phone) the panel is solid. [onGone] fires once it has finished closing.
 */
@Composable
fun GlassMenuHost(
    open: Boolean, anchor: Offset, backdrop: LayerBackdrop?, onClose: () -> Unit, onGone: () -> Unit,
    panelWidth: androidx.compose.ui.unit.Dp = 232.dp, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(open) {
        if (open) progress.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 500f))
        else { progress.animateTo(0f, tween(170)); onGone() }
    }
    BackHandler(enabled = open, onBack = onClose)
    val insets = WindowInsets.safeDrawing

    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = progress.value.coerceIn(0f, 1f) }
                    .background(Color.Black.copy(alpha = 0.25f))
                    .clickable(remember { MutableInteractionSource() }, indication = null, enabled = open, onClick = onClose)
            )
            Column(
                Modifier
                    .pointerInput(Unit) {}   // taps between rows must not reach the scrim
                    .shadow(24.dp, MenuShape)
                    .menuGlass(backdrop, MenuShape)
                    .verticalScroll(rememberScrollState())
                    .padding(8.dp),
                content = content
            )
        }
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val margin = 14.dp.roundToPx()
        val gap = 18.dp.roundToPx()
        val top = insets.getTop(this) + 8.dp.roundToPx()
        val bottom = height - insets.getBottom(this) - 12.dp.roundToPx()
        val scrim = measurables[0].measure(Constraints.fixed(width, height))
        val pw = panelWidth.roundToPx().coerceAtMost(width - margin * 2)
        val panel = measurables[1].measure(
            Constraints(minWidth = pw, maxWidth = pw, maxHeight = (bottom - top).coerceAtLeast(0))
        )
        val x = (anchor.x.toInt() + 24.dp.roundToPx() - panel.width).coerceIn(margin, (width - margin - panel.width).coerceAtLeast(margin))
        // Drops down from the button; only opens upwards when there is no room below it.
        val down = anchor.y + gap + panel.height <= bottom
        val y = (if (down) anchor.y.toInt() + gap else anchor.y.toInt() - gap - panel.height)
            .coerceIn(top, (bottom - panel.height).coerceAtLeast(top))
        layout(width, height) {
            scrim.place(0, 0)
            panel.placeWithLayer(x, y) {
                val p = progress.value
                alpha = (p * 2.5f).coerceIn(0f, 1f)
                transformOrigin = TransformOrigin(((anchor.x - x) / panel.width).coerceIn(0f, 1f), if (down) 0f else 1f)
                scaleX = 0.3f + 0.7f * p
                scaleY = 0.3f + 0.7f * p
            }
        }
    }
}

/** "Add to my list" as a glass menu. */
@Composable
fun ListStatusMenu(data: AppData, t: Title, anchor: Offset, backdrop: LayerBackdrop?, onGone: () -> Unit) {
    val close = { data.listTarget = null }
    val current = data.statusOf(t)
    GlassMenuHost(data.listTarget != null, anchor, backdrop, close, onGone) {
        Text(
            t.name, Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        ListStatus.entries.forEach { s ->
            MenuRow(s.label, listStatusIcon(s), selected = current == s) { data.setListStatus(t, s); close() }
        }
        data.listExtra?.let { extra -> MenuRow("Remove from Continue watching", Ti.X) { extra(); close() } }
        if (current != null) {
            MenuDivider()
            MenuRow("Remove", Ti.Trash, tint = MaterialTheme.colorScheme.error) { data.setListStatus(t, null); close() }
        }
    }
}

/** Tap on the avatar: who is signed in, with the way into the profile page and to another profile. */
@Composable
fun ProfileMenu(
    data: AppData, open: Boolean, anchor: Offset, backdrop: LayerBackdrop?,
    onClose: () -> Unit, onGone: () -> Unit, onOpenProfile: () -> Unit, onSwitch: () -> Unit
) {
    val me = data.activeProfile
    GlassMenuHost(open, anchor, backdrop, onClose, onGone, panelWidth = 256.dp) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            ProfilePic(me, 48.dp, circle = true, ring = false)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(me.name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val n = data.watchlist.size
                Text(
                    if (n == 1) "1 title in your list" else "$n titles in your list",
                    color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 1
                )
            }
        }
        MenuDivider()
        MenuRow("Open profile", Ti.User) { onOpenProfile(); onClose() }
        if (data.profiles.size > 1) MenuRow("Switch profile", Ti.Users) { onSwitch(); onClose() }
    }
}

@Composable
internal fun MenuDivider() {
    Box(Modifier.padding(horizontal = 10.dp, vertical = 6.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.12f)))
}

@Composable
internal fun MenuRow(label: String, icon: ImageVector?, selected: Boolean = false, tint: Color = Color.White, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)
            .heightIn(min = 44.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = tint)
        Text(
            label, Modifier.weight(1f).padding(start = if (icon != null) 14.dp else 4.dp), color = tint, fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
        if (selected) Icon(Ti.Check, "Selected", Modifier.width(18.dp).height(18.dp), tint = tint)
    }
}

/** One choice in a [DropMenu]. */
class DropItem(val label: String, val icon: ImageVector? = null, val selected: Boolean = false, val onClick: () -> Unit)

/** A list of choices shown as a glass menu dropping from the finger. Shown through [LocalDropMenu]. */
class DropMenu(val title: String?, val items: List<DropItem>)

/** Provided by the app root, which owns the glass backdrop the menu frosts. */
val LocalDropMenu = androidx.compose.runtime.staticCompositionLocalOf<(DropMenu) -> Unit> { {} }

/** A settings field showing the current choice; tapping it drops the [menu] down. */
@Composable
fun DropdownField(value: String, menu: DropMenu, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val cs = MaterialTheme.colorScheme
    val show = LocalDropMenu.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHigh)
            .clickable { show(menu) }.heightIn(min = 52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), tint = cs.onSurfaceVariant)
        Text(
            value, Modifier.weight(1f).padding(start = if (icon != null) 12.dp else 0.dp), color = cs.onSurface,
            fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Icon(Ti.ChevronDown, null, Modifier.size(20.dp), tint = cs.onSurfaceVariant)
    }
}

/** A single-choice setting: a glass drop-down on touch, chips on TV (a remote has no finger to drop a menu from). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun <T> ChoiceField(title: String?, choices: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    if (FlixLayout.isTv) {
        androidx.compose.foundation.layout.FlowRow(
            modifier, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
        ) { choices.forEach { (v, label) -> FlixChip(label, v == selected, { onPick(v) }) } }
        return
    }
    DropdownField(
        choices.firstOrNull { it.first == selected }?.second ?: "",
        DropMenu(title, choices.map { (v, label) -> DropItem(label, null, v == selected) { onPick(v) } }),
        modifier
    )
}
