package com.raman.coverflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Opaque page-coloured strip behind the status bar (plus [height] for a header row). [alpha] reveals it on scroll. */
@Composable
fun SolidTopBar(modifier: Modifier = Modifier, height: Dp = 0.dp, alpha: () -> Float = { 1f }) {
    Box(
        modifier.fillMaxWidth().graphicsLayer { this.alpha = alpha() }
            .background(MaterialTheme.colorScheme.background).statusBarsPadding().height(height)
    )
}
