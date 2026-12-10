package com.raman.coverflix.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Bridge between MainActivity's picture-in-picture callbacks and whichever player is on screen. */
object PipHost {
    /** True while the activity is shown in the floating picture-in-picture window. */
    var inPip by mutableStateOf(false)

    /** Set by the player while a video is up; MainActivity calls it from onUserLeaveHint. */
    @Volatile var enter: (() -> Unit)? = null
}
