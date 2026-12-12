package com.raman.coverflix.ui

import androidx.compose.animation.core.Animatable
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
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
                .clip(CircleShape).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 18.dp, vertical = 10.dp),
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
