package com.raman.coverflix.ui

import androidx.compose.foundation.border
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/** The player's motion, matching CoverPlay: plain fades for chrome, a no-bounce slide for panels, springs for pop-ins. */
internal object PlayerMotion {
    val controlsEnter get() = fadeIn(tween(160, easing = LinearEasing))
    val controlsExit get() = fadeOut(tween(120, easing = LinearEasing))
    val panelEnter get() = slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it }
    val panelExit get() = slideOutHorizontally(tween(210, easing = FastOutLinearInEasing)) { it }
    /** Pills in the top toast lane: drop in from just above with a light spring, leave upwards. */
    val toastEnter get() = fadeIn(tween(140)) + slideInVertically(spring(0.85f, 500f)) { -it / 2 } + scaleIn(spring(0.85f, 500f), initialScale = 0.92f)
    val toastExit get() = fadeOut(tween(120)) + slideOutVertically(tween(140)) { -it / 3 }
    fun popIn(from: Float = 0.86f) = scaleIn(spring(0.7f, 600f), initialScale = from) + fadeIn(tween(100))
    fun popOut(to: Float = 0.9f) = scaleOut(spring(1f, 1200f), targetScale = to) + fadeOut(tween(120))
}

/** Double-tap feedback: a ripple from the edge and a pill whose chevrons light up in the skip's direction. */
@Composable
internal fun SeekRipple(forward: Boolean, seconds: Int, token: Int, modifier: Modifier = Modifier) {
    val ripple = remember { Animatable(0f) }
    val press = remember { Animatable(0.94f) }
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(token) {
        launch { ripple.snapTo(0f); ripple.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
        launch { press.snapTo(0.94f); press.animateTo(1f, spring(1f, 600f)) }
        sweep.snapTo(0f); sweep.animateTo(1f, tween(480, easing = LinearEasing))
    }
    Box(modifier.clipToBounds(), Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val p = ripple.value
            if (p < 0.999f) drawCircle(
                Color.White.copy(alpha = 0.16f * (1f - p)), size.height * (0.25f + 0.45f * p),
                Offset(if (forward) size.width else 0f, size.height / 2)
            )
        }
        Row(
            Modifier.graphicsLayer { scaleX = press.value; scaleY = press.value }
                .plGlass().padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                repeat(2) { i ->
                    val order = if (forward) i else 1 - i
                    Icon(
                        if (forward) Ti.ChevronsRight else Ti.ChevronsLeft, null,
                        Modifier.size(20.dp).graphicsLayer {
                            val phase = (sweep.value * 1.4f - order * 0.25f).coerceIn(0f, 1f)
                            alpha = 0.4f + 0.6f * sin(phase * PI.toFloat()).coerceIn(0f, 1f)
                        },
                        tint = Color.White
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text((if (forward) "+" else "−") + "${seconds}s", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}


private val LevelScrim = Color.Black.copy(alpha = 0.52f)
private val LevelBoost = Color(0xFFFFB74D)

/**
 * Brightness / volume feedback: one slim glass capsule for both, with the percentage on top, a thin accent track and
 * the icon below. Volume past 100 % turns amber. Each shows opposite the swiping finger:
 * brightness on the right, volume on the left.
 */
@Composable
internal fun LevelIndicator(
    visible: Boolean, icon: ImageVector, percent: Int, value: Float, onRight: Boolean, modifier: Modifier = Modifier
) {
    val accent = androidx.compose.material3.MaterialTheme.colorScheme.primary
    val animated by animateFloatAsState(value, spring(1f, 900f), label = "levelFill")
    val boost = (animated - 1f).coerceIn(0f, 1f)
    // Past 100 % the track restarts in amber, filling over the accent.
    val tint = if (boost > 0f) LevelBoost else Color.White
    val pill = RoundedCornerShape(50)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(120)) + slideInHorizontally(spring(0.85f, 500f)) { if (onRight) it / 8 else -it / 8 },
        exit = fadeOut(tween(200)),
        modifier = modifier
    ) {
        val cutout = androidx.compose.foundation.layout.WindowInsets.displayCutout.asPaddingValues()
        val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
        val side = maxOf(cutout.calculateLeftPadding(dir), cutout.calculateRightPadding(dir))
        Box(Modifier.fillMaxSize().padding(horizontal = side)) {
            Column(
                Modifier.align(if (onRight) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 28.dp).width(44.dp)
                    .plGlass(pill)
                    .padding(vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "$percent", color = tint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")
                )
                Box(Modifier.width(6.dp).height(110.dp).clip(pill).background(Color.White.copy(alpha = 0.2f))) {
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(animated.coerceIn(0f, 1f)).clip(pill).background(accent))
                    if (boost > 0.001f) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(boost).clip(pill).background(LevelBoost))
                }
                Icon(icon, null, Modifier.size(18.dp), tint = tint)
            }
        }
    }
}
