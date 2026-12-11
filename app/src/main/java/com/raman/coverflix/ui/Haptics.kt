package com.raman.coverflix.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalView
import kotlin.math.roundToInt

/** How a haptic should feel: a light tick (taps, toggles, selection), a firm click (confirm, long press) or a heavy thud. */
enum class Haptic { TICK, CLICK, HEAVY }

/**
 * Premium haptics for the whole app. Instead of the stock "buzz" the system gives every tap, this plays the phone's own
 * haptic primitives (crisp tick / click / thud, API 30+ with a supporting motor), scaled by the strength chosen in
 * Settings → Appearance. Phones without primitives fall back to a short amplitude-scaled pulse; phones without a vibrator
 * use the platform constants. The system's "touch feedback" switch is always respected.
 *
 * [CoverFlixApp] replaces Compose's LocalHapticFeedback with [rememberFlixHapticFeedback], so every existing
 * `haptic.performHapticFeedback(...)` call in the app uses this engine automatically.
 */
object FlixHaptics {
    private const val PREFS = "reikai_haptics"
    private const val KEY_STRENGTH = "strength"
    const val DEFAULT_STRENGTH = 55

    @Volatile private var cached = -1

    fun strength(context: Context): Int {
        if (cached < 0) {
            cached = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getInt(KEY_STRENGTH, DEFAULT_STRENGTH).coerceIn(0, 100)
        }
        return cached
    }

    fun setStrength(context: Context, value: Int) {
        val v = value.coerceIn(0, 100)
        cached = v
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_STRENGTH, v).apply()
    }

    fun label(strength: Int): String = when {
        strength <= 0 -> "Off"
        strength < 34 -> "Light"
        strength < 67 -> "Medium"
        else -> "Strong"
    }

    /** [force] ignores the system touch-feedback switch (used for the live preview in Settings). */
    fun perform(view: View, kind: Haptic = Haptic.TICK, force: Boolean = false) {
        // TVs have no motor and some ship broken vibrator services; a failure here (inside a press effect) used to
        // take the whole UI down with it.
        if (FlixLayout.isTv) return
        runCatching { performUnsafe(view, kind, force) }
    }

    private fun performUnsafe(view: View, kind: Haptic, force: Boolean) {
        val context = view.context
        val level = strength(context)
        if (level <= 0) return
        if (!force && !systemEnabled(context)) return

        val vibrator = vibratorOf(context)
        if (vibrator == null || !vibrator.hasVibrator()) {
            view.performHapticFeedback(
                if (kind == Haptic.TICK) HapticFeedbackConstants.VIRTUAL_KEY else HapticFeedbackConstants.LONG_PRESS
            )
            return
        }
        val f = (level / 100f).coerceIn(0.02f, 1f)
        val effect: VibrationEffect? = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && primitivesSupported(vibrator, kind) -> {
                val primitive = when (kind) {
                    Haptic.TICK -> VibrationEffect.Composition.PRIMITIVE_TICK
                    Haptic.CLICK -> VibrationEffect.Composition.PRIMITIVE_CLICK
                    Haptic.HEAVY -> VibrationEffect.Composition.PRIMITIVE_THUD
                }
                VibrationEffect.startComposition().addPrimitive(primitive, (0.14f + 0.86f * f).coerceIn(0f, 1f)).compose()
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && vibrator.hasAmplitudeControl() -> {
                val amplitude = (8 + 247 * f).roundToInt().coerceIn(1, 255)
                val base = when (kind) { Haptic.TICK -> 12L; Haptic.CLICK -> 22L; Haptic.HEAVY -> 34L }
                VibrationEffect.createOneShot((base * (0.6f + 0.9f * f)).roundToInt().toLong().coerceAtLeast(5L), amplitude)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                VibrationEffect.createOneShot(if (kind == Haptic.TICK) 12L else 24L, VibrationEffect.DEFAULT_AMPLITUDE)
            else -> null
        }
        val ok = if (effect != null) {
            runCatching { vibrator.vibrate(effect) }.isSuccess
        } else {
            @Suppress("DEPRECATION")
            runCatching { vibrator.vibrate((if (kind == Haptic.TICK) 12L else 24L)) }.isSuccess
        }
        // Vibrator refused (missing permission, OEM restriction): use the view's own haptic so a tap is never silent.
        if (!ok) view.performHapticFeedback(
            if (kind == Haptic.TICK) HapticFeedbackConstants.VIRTUAL_KEY else HapticFeedbackConstants.LONG_PRESS
        )
    }

    private fun primitivesSupported(vibrator: Vibrator, kind: Haptic): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        val primitive = when (kind) {
            Haptic.TICK -> VibrationEffect.Composition.PRIMITIVE_TICK
            Haptic.CLICK -> VibrationEffect.Composition.PRIMITIVE_CLICK
            Haptic.HEAVY -> VibrationEffect.Composition.PRIMITIVE_THUD
        }
        return runCatching { vibrator.areAllPrimitivesSupported(primitive) }.getOrDefault(false)
    }

    private fun systemEnabled(context: Context): Boolean =
        runCatching { Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0 }.getOrDefault(true)

    private fun vibratorOf(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
}

/** A Compose [HapticFeedback] that plays [FlixHaptics]. Provided at the app root in place of the stock one. */
@Composable
fun rememberFlixHapticFeedback(): HapticFeedback {
    val view = LocalView.current
    return remember(view) {
        object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                FlixHaptics.perform(view, if (hapticFeedbackType == HapticFeedbackType.LongPress) Haptic.CLICK else Haptic.TICK)
            }
        }
    }
}

/** Fire-and-forget haptic from a composable: `val buzz = rememberHaptic(); … buzz(Haptic.CLICK)`. */
@Composable
fun rememberHaptic(): (Haptic) -> Unit {
    val view = LocalView.current
    return remember(view) { { kind -> FlixHaptics.perform(view, kind) } }
}

/**
 * Plays [kind] the moment [source] reports a press. Listens to the raw interaction stream instead of
 * `collectIsPressedAsState()`: inside scrolling lists a quick tap emits Press and Release in the same frame, so the
 * pressed *state* never reads true and the haptic was skipped. The stream sees every press.
 */
@Composable
fun PressHaptic(source: InteractionSource, kind: Haptic?) {
    val view = LocalView.current
    val current by rememberUpdatedState(kind)
    LaunchedEffect(source, view) {
        source.interactions.collect { interaction ->
            if (interaction is PressInteraction.Press) current?.let { FlixHaptics.perform(view, it) }
        }
    }
}
