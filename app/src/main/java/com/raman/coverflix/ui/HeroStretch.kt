package com.raman.coverflix.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * "pull the hero down and it stretches". Overscroll at the very top is turned into [stretchPx]:
 * the hero grows by that many pixels ([heroStretchHeight]) while its picture zooms to fill it
 * ([heroStretchZoom]). Release springs it back. Works with any scrollable (LazyColumn or verticalScroll):
 * attach [nestedScrollConnection] above the scrollable and say when it is at the top.
 */
private const val DRAG_RESISTANCE = 0.55f
private const val RELEASE_ABSORB = 0.35f
private const val FRAME_TO_VELOCITY = 60f
private val ReleaseSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 320f)
private val BounceSpring = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 110f)

@Stable
class HeroStretchState internal constructor(
    private val scope: CoroutineScope,
    private val maxStretchPx: Float,
    private val isAtTop: () -> Boolean,
    private val onRelease: (Float) -> Unit
) {
    private val anim = Animatable(0f)
    private var settleJob: Job? = null
    private var flingAbsorbed = false

    /** Current overscroll in pixels (0 when idle). Read it inside layout / draw lambdas only. */
    val stretchPx: Float get() = anim.value

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput) flingAbsorbed = false
            val stretch = anim.value
            // Scrolling back up while stretched first eats the stretch, then the list moves.
            if (available.y < 0f && stretch > 0f) {
                val consumed = available.y.coerceAtLeast(-stretch)
                snapTo(stretch + consumed)
                return Offset(0f, consumed)
            }
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y <= 0f || !isAtTop()) return Offset.Zero
            if (source == NestedScrollSource.UserInput) {
                val stretch = anim.value
                // The further it stretches, the harder it pulls back.
                val resistance = DRAG_RESISTANCE * (1f - stretch / maxStretchPx).coerceIn(0f, 1f)
                snapTo(stretch + available.y * resistance)
            } else if (!flingAbsorbed) {
                // A fling that runs into the top gets absorbed as one soft bounce.
                flingAbsorbed = true
                if (settleJob?.isActive != true) settle(available.y * FRAME_TO_VELOCITY, BounceSpring)
            }
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (anim.value <= 0.5f) return Velocity.Zero
            if (settleJob?.isActive != true) {
                onRelease(anim.value)
                settle(available.y * RELEASE_ABSORB, ReleaseSpring)
            }
            return Velocity(0f, available.y)
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            flingAbsorbed = false
            if (anim.value > 0.5f && settleJob?.isActive != true) settle(0f, ReleaseSpring)
            return if (available.y > 0f && isAtTop()) Velocity(0f, available.y) else Velocity.Zero
        }
    }

    private fun snapTo(value: Float) {
        scope.launch { anim.snapTo(value.coerceIn(0f, maxStretchPx)) }
    }

    private fun settle(initialVelocity: Float, spec: SpringSpec<Float>) {
        settleJob = scope.launch { anim.animateTo(0f, spec, initialVelocity) }
    }
}

/**
 * @param onRelease called once when the finger lifts while stretched, with the stretch in px
 *   (Home uses it as pull-to-refresh).
 * @param isAtTop whether the scrollable is at its very start.
 */
@Composable
fun rememberHeroStretchState(
    maxStretch: Dp = 200.dp,
    onRelease: (Float) -> Unit = {},
    isAtTop: () -> Boolean
): HeroStretchState {
    val scope = rememberCoroutineScope()
    val maxPx = with(LocalDensity.current) { maxStretch.toPx() }
    val top = rememberUpdatedState(isAtTop)
    val released = rememberUpdatedState(onRelease)
    return remember(maxPx) { HeroStretchState(scope, maxPx, { top.value() }, { released.value(it) }) }
}

/** Hero height = [baseHeight] + the current stretch. */
fun Modifier.heroStretchHeight(baseHeight: Dp, stretchPx: () -> Float): Modifier =
    layout { measurable, constraints ->
        val h = baseHeight.roundToPx() + stretchPx().coerceAtLeast(0f).roundToInt()
        val p = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
        layout(p.width, h) { p.place(0, 0) }
    }

/** Scales the picture from its top-centre so it always covers the grown hero. */
fun Modifier.heroStretchZoom(stretchPx: () -> Float): Modifier = graphicsLayer {
    val zoom = 1f + stretchPx().coerceAtLeast(0f) / size.height.coerceAtLeast(1f)
    transformOrigin = TransformOrigin(0.5f, 0f)
    scaleX = zoom
    scaleY = zoom
}
