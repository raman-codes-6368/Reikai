package com.raman.coverflix.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.Playlist

/** Dialog with no fade: the card pops in on a bouncy spring. */
@Composable
fun FlixDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val p by animateFloatAsState(if (shown) 1f else 0f, flixSpring(0.85f, 500f), label = "dialogPop")
        Box(
            Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier
                    .graphicsLayer {
                        val s = (0.72f + 0.28f * p).coerceAtLeast(0.01f)
                        scaleX = s; scaleY = s
                        translationY = (1f - p) * 40.dp.toPx()
                    }
                    .padding(20.dp).widthIn(max = 420.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(0.75.dp, CardBorderColor, RoundedCornerShape(24.dp))
                    .clickable(remember { MutableInteractionSource() }, null) { }
            ) { content() }
        }
    }
}
