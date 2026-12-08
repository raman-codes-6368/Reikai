package com.raman.coverflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.PinGuard
import com.raman.coverflix.data.ProfileLock
import kotlinx.coroutines.delay

private const val PIN_LEN = ProfileLock.PIN_LENGTH

/** Dots + number pad. Calls [onComplete] with the PIN once [PIN_LEN] digits are in; [error] shakes the dots red. */
@Composable
private fun PinPad(error: String?, onComplete: (String) -> Unit, enabled: Boolean = true, resetKey: Int = 0) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    var pin by remember(resetKey) { mutableStateOf("") }
    fun press(d: String) {
        if (!enabled || pin.length >= PIN_LEN) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        pin += d
        if (pin.length == PIN_LEN) onComplete(pin)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.height(20.dp)) {
            repeat(PIN_LEN) { i ->
                Box(
                    Modifier.size(16.dp).clip(CircleShape)
                        .background(
                            when {
                                error != null -> cs.error
                                i < pin.length -> cs.primary
                                else -> cs.surfaceContainerHighest
                            }
                        )
                )
            }
        }
        Text(
            error ?: " ", Modifier.padding(top = 10.dp).height(20.dp), color = cs.error,
            style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(10.dp))
        val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "⌫"))
        rows.forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 5.dp)) {
                r.forEach { k ->
                    Box(
                        Modifier.size(68.dp).clip(CircleShape)
                            .background(if (k.isEmpty()) androidx.compose.ui.graphics.Color.Transparent else cs.surfaceContainerHighest)
                            .clickable(enabled = k.isNotEmpty() && enabled) {
                                if (k == "⌫") { if (pin.isNotEmpty()) pin = pin.dropLast(1) } else press(k)
                            },
                        Alignment.Center
                    ) { Text(k, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@Composable
private fun LockCard(title: String, subtitle: String, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.14f)), Alignment.Center) {
            Icon(Ti.Lock, null, Modifier.size(26.dp), tint = cs.primary)
        }
        Text(title, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        Text(
            subtitle, Modifier.padding(top = 4.dp, bottom = 18.dp), color = cs.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center
        )
        content()
    }
}

/** Ask for the PIN of a locked profile. [check] verifies it; [onSuccess] runs once it is right. */
@Composable
fun PinEntryDialog(
    title: String, subtitle: String, check: (String) -> Boolean, onDismiss: () -> Unit, onSuccess: () -> Unit
) {
    var error by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableStateOf(0) }
    var wait by remember { mutableStateOf(PinGuard.remainingMs()) }
    LaunchedEffect(wait > 0, tries) {
        while (PinGuard.remainingMs() > 0) { wait = PinGuard.remainingMs(); delay(500) }
        if (wait > 0) { wait = 0; error = null; tries++ }
    }
    FlixDialog(onDismiss) {
        LockCard(title, subtitle) {
            PinPad(
                error = if (wait > 0) "Too many tries. Wait ${(wait + 999) / 1000}s" else error,
                enabled = wait == 0L, resetKey = tries,
                onComplete = { pin ->
                    if (check(pin)) { PinGuard.ok(); onSuccess() }
                    else { PinGuard.miss(); wait = PinGuard.remainingMs(); error = "Wrong PIN"; tries++ }
                }
            )
        }
    }
}

/** Pick a new PIN: enter it, then enter it again. */
@Composable
fun PinSetDialog(title: String = "Set a PIN", onDismiss: () -> Unit, onSet: (String) -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableStateOf(0) }
    FlixDialog(onDismiss) {
        LockCard(
            title,
            if (first == null) "Choose a $PIN_LEN-digit PIN for this profile" else "Enter it once more to confirm"
        ) {
            PinPad(error = error, resetKey = tries, onComplete = { pin ->
                val f = first
                when {
                    f == null -> { first = pin; error = null; tries++ }
                    f == pin -> onSet(pin)
                    else -> { first = null; error = "PINs didn’t match, start again"; tries++ }
                }
            })
        }
    }
}
