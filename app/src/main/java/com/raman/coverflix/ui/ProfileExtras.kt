package com.raman.coverflix.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ───────────────────────── Glow that follows the avatar ─────────────────────────

/** A vivid colour taken from the profile's avatar picture (or the emoji avatar's own colour). Null while it loads. */
@Composable
fun rememberAvatarGlow(p: UserProfile): Color? {
    val ctx = LocalContext.current
    var c by remember(p.avatarUrl, p.avatar) {
        mutableStateOf<Color?>(if (p.avatarUrl.isBlank()) AvatarStyles[p.avatar.mod(AvatarStyles.size)].from else null)
    }
    LaunchedEffect(p.avatarUrl) {
        if (p.avatarUrl.isBlank()) return@LaunchedEffect
        val res = runCatching {
            ctx.imageLoader.execute(ImageRequest.Builder(ctx).data(p.avatarUrl).size(48).allowHardware(false).build())
        }.getOrNull() as? SuccessResult ?: return@LaunchedEffect
        c = withContext(Dispatchers.Default) { runCatching { dominant(res.drawable) }.getOrNull() } ?: c
    }
    return c
}

/** Saturation- and brightness-weighted average colour, then lifted so it glows on a dark page. */
private fun dominant(d: android.graphics.drawable.Drawable): Color {
    val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
    d.setBounds(0, 0, 32, 32); d.draw(android.graphics.Canvas(bmp))
    var r = 0.0; var g = 0.0; var b = 0.0; var w = 0.0
    val hsv = FloatArray(3)
    for (y in 0 until 32) for (x in 0 until 32) {
        val px = bmp.getPixel(x, y)
        android.graphics.Color.colorToHSV(px, hsv)
        val wt = (hsv[1] * hsv[2]).toDouble() + 0.02
        r += android.graphics.Color.red(px) * wt; g += android.graphics.Color.green(px) * wt; b += android.graphics.Color.blue(px) * wt; w += wt
    }
    android.graphics.Color.colorToHSV(android.graphics.Color.rgb((r / w).toInt(), (g / w).toInt(), (b / w).toInt()), hsv)
    hsv[1] = hsv[1].coerceAtLeast(0.55f); hsv[2] = hsv[2].coerceAtLeast(0.85f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

// ───────────────────────── Own pictures ─────────────────────────

/**
 * Opens the gallery; the chosen picture is shrunk (and centre-cropped to a square when [square]) into the app's own
 * storage and [onPicked] gets a file URL that Coil can load.
 */
@Composable
fun rememberImageImporter(square: Boolean, maxSide: Int, onPicked: (String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(onPicked)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val url = saveProfileImage(ctx, uri, square, maxSide)
            if (url != null) latest(url) else Toast.makeText(ctx, "Couldn’t use that picture", Toast.LENGTH_SHORT).show()
        }
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

private suspend fun saveProfileImage(ctx: Context, uri: Uri, square: Boolean, maxSide: Int): String? = withContext(Dispatchers.IO) {
    runCatching {
        val cr = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        var bmp = cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }!!
        val turn = when (cr.openInputStream(uri)?.use { android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }) {
            6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f
        }
        if (turn != 0f) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(turn) }, true)
        if (square) {
            val s = minOf(bmp.width, bmp.height)
            bmp = Bitmap.createBitmap(bmp, (bmp.width - s) / 2, (bmp.height - s) / 2, s, s)
        }
        val scale = maxSide / maxOf(bmp.width, bmp.height).toFloat()
        if (scale < 1f) bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true)
        val dir = File(ctx.filesDir, "profile_art").apply { mkdirs() }
        val file = File(dir, "${System.currentTimeMillis()}.jpg")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        Uri.fromFile(file).toString()
    }.getOrNull()
}
