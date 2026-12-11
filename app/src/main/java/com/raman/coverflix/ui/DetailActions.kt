@file:OptIn(ExperimentalFoundationApi::class)

package com.raman.coverflix.ui

import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

data class DetailAction(val label: String, val icon: ImageVector, val active: Boolean = false, val onClick: () -> Unit)

/**
 * action row: a big primary button plus a "···" button. Tapping the dots slides the secondary
 * actions out horizontally, squeezing the primary button; tapping again tucks them back in.
 */
@Composable
fun DetailActionRow(
    primaryLabel: String,
    primaryIcon: ImageVector?,
    onPrimary: () -> Unit,
    actions: List<DetailAction>,
    modifier: Modifier = Modifier,
    height: Dp = 54.dp,
    accent: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var expanded by remember { mutableStateOf(false) }
    val p by animateFloatAsState(if (expanded) 1f else 0f, tween(240, easing = FastOutSlowInEasing), label = "actionMenu")
    val gap = 10.dp

    // TV: a button bar sized like a TV app's, not stretched across the whole 16:9 screen.
    Row(
        modifier.then(if (FlixLayout.isTv) Modifier.widthIn(max = 540.dp) else Modifier).fillMaxWidth().height(height),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.weight(1f).height(height).clip(RoundedCornerShape(40.dp)).background(if (accent) cs.primary else cs.onBackground)
                .bounceClick(Haptic.CLICK, onPrimary),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                if (primaryIcon != null) {
                    Icon(primaryIcon, null, Modifier.size(20.dp), tint = if (accent) cs.onPrimary else cs.background)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    primaryLabel, Modifier.padding(horizontal = 4.dp), color = if (accent) cs.onPrimary else cs.background, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold
                )
            }
        }
        if (actions.isNotEmpty()) {
            Spacer(Modifier.width(gap))
            actions.forEach { a ->
                Box(Modifier.width(height * p).height(height).graphicsLayer { clip = true }, Alignment.Center) {
                    if (p > 0.01f) {
                        Box(
                            Modifier.size(height)
                                .graphicsLayer { alpha = p; scaleX = 0.86f + 0.14f * p; scaleY = 0.86f + 0.14f * p }
                                .clip(CircleShape)
                                .background(if (a.active) cs.onBackground else cs.surfaceContainerHighest)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    a.onClick()
                                },
                            Alignment.Center
                        ) {
                            Icon(a.icon, a.label, Modifier.size(22.dp), tint = if (a.active) cs.background else cs.onSurface)
                        }
                    }
                }
                Spacer(Modifier.width(gap * p))
            }
            Box(
                Modifier.size(height).clip(CircleShape)
                    .background(if (expanded) cs.onBackground else cs.surfaceContainerHighest)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        expanded = !expanded
                    },
                Alignment.Center
            ) {
                Icon(
                    Ti.DotsHorizontal, "More actions", Modifier.size(24.dp).graphicsLayer { rotationZ = 90f * p },
                    tint = if (expanded) cs.background else cs.onSurface
                )
            }
        }
    }
}
