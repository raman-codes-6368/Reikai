package com.raman.coverflix.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.layout.ContentScale
import com.raman.coverflix.data.UserProfile
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class AvatarStyle(val emoji: String, val from: Color, val to: Color)

val AvatarStyles = listOf(
    AvatarStyle("🦊", Color(0xFFFF7A18), Color(0xFFFFC371)),
    AvatarStyle("🐼", Color(0xFF3A3F47), Color(0xFF9AA5B1)),
    AvatarStyle("🦁", Color(0xFFF2994A), Color(0xFFF2C94C)),
    AvatarStyle("🐸", Color(0xFF11998E), Color(0xFF38EF7D)),
    AvatarStyle("🐙", Color(0xFFDA22FF), Color(0xFF9733EE)),
    AvatarStyle("🦄", Color(0xFFFF6FD8), Color(0xFF3813C2)),
    AvatarStyle("🐲", Color(0xFF0F9B0F), Color(0xFF7BC86C)),
    AvatarStyle("🤖", Color(0xFF396AFC), Color(0xFF2948FF)),
    AvatarStyle("👻", Color(0xFF8E9EAB), Color(0xFFEEF2F3)),
    AvatarStyle("🚀", Color(0xFFFF416C), Color(0xFFFF4B2B)),
    AvatarStyle("🎬", Color(0xFF232526), Color(0xFF616B73)),
    AvatarStyle("🍿", Color(0xFFF7971E), Color(0xFFFFD200)),
)

/**
 * Shared avatar frame. The ring is drawn OUTSIDE the picture (the picture gets inset padding instead of being
 * overlapped by the border), so nothing is clipped by the ring.
 */
@Composable
private fun AvatarFrame(
    size: Dp, modifier: Modifier, circle: Boolean, ring: Boolean, label: String,
    background: Modifier, content: @Composable () -> Unit
) {
    val corner by animateFloatAsState(if (circle) 50f else 34f, flixSpring(0.5f, 500f), label = label)
    val shape = RoundedCornerShape(corner.toInt().coerceIn(0, 50))
    val gap = if (ring) (size.value * 0.05f).coerceIn(2f, 5f).dp else 0.dp
    val ringMod = if (ring) Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, shape) else Modifier
    Box(modifier.size(size).then(ringMod).padding(if (ring) gap + 1.dp else 0.dp), Alignment.Center) {
        Box(Modifier.fillMaxSize().clip(shape).then(background), Alignment.Center) { content() }
    }
}

/** Gradient emoji avatar. The corners morph from squircle to a full circle when [selected] (M3E shape morph). */
@Composable
fun ProfileAvatar(
    index: Int, size: Dp, modifier: Modifier = Modifier, selected: Boolean = false,
    circle: Boolean = selected, ring: Boolean = selected
) {
    val st = AvatarStyles[index.mod(AvatarStyles.size)]
    AvatarFrame(size, modifier, circle, ring, "avatarCorner", Modifier.background(Brush.linearGradient(listOf(st.from, st.to)))) {
        Text(st.emoji, fontSize = (size.value * 0.46f).sp)
    }
}

/**
 * A profile's picture: anime character art when one is picked, the emoji avatar otherwise.
 * Same squircle → circle morph and ring as [ProfileAvatar]. Art is framed on the face (upper part of the image).
 */
@Composable
fun ProfilePic(
    profile: UserProfile, size: Dp, modifier: Modifier = Modifier, selected: Boolean = false,
    circle: Boolean = selected, ring: Boolean = selected
) {
    if (profile.avatarUrl.isBlank()) {
        ProfileAvatar(profile.avatar, size, modifier, selected, circle, ring)
        return
    }
    AvatarFrame(size, modifier, circle, ring, "picCorner", Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        coil.compose.AsyncImage(
            profile.avatarUrl, "${profile.name} profile picture", Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -0.55f)
        )
    }
}

class BannerStyle(val name: String, val from: Color, val to: Color)

/** Gradient banners for anyone who doesn't want anime art behind their profile. */
val BannerStyles = listOf(
    BannerStyle("Sakura", Color(0xFFFF7EB3), Color(0xFF7B2FF7)),
    BannerStyle("Sunset", Color(0xFFFF512F), Color(0xFFF09819)),
    BannerStyle("Ocean", Color(0xFF00C6FF), Color(0xFF0072FF)),
    BannerStyle("Matcha", Color(0xFF56AB2F), Color(0xFFA8E063)),
    BannerStyle("Night", Color(0xFF0F2027), Color(0xFF2C5364)),
    BannerStyle("Neon", Color(0xFFF953C6), Color(0xFF00E5FF)),
    BannerStyle("Ember", Color(0xFF42275A), Color(0xFFE94057)),
    BannerStyle("Slate", Color(0xFF232526), Color(0xFF616B73)),
)

/** The colours behind a profile when it has no banner art: the picked preset, or the avatar's own gradient. */
fun bannerColors(p: UserProfile, auto: Color? = null): Pair<Color, Color> =
    BannerStyles.getOrNull(p.bannerStyle)?.let { it.from to it.to }
        ?: if (p.accent != 0) Color(p.accent).let { it to androidx.compose.ui.graphics.lerp(it, Color.White, 0.35f) }
        else (if (p.glow != 0) Color(p.glow) else auto ?: AvatarStyles[p.avatar.mod(AvatarStyles.size)].from).let {
            it to androidx.compose.ui.graphics.lerp(it, Color(0xFF14101F), 0.55f)
        }

/** The colours of the avatar's glow and ring: the chosen glow, else the accent, else what the avatar picture suggests. */
fun profileColors(p: UserProfile, auto: Color? = null): Pair<Color, Color> {
    val base = when {
        p.glow != 0 -> Color(p.glow)
        p.accent != 0 -> Color(p.accent)
        else -> auto ?: AvatarStyles[p.avatar.mod(AvatarStyles.size)].from
    }
    return base to androidx.compose.ui.graphics.lerp(base, Color.White, 0.35f)
}

/** Accent swatches offered in the profile editor (ARGB). */
val ProfileAccents = listOf(
    0xFFFF5C8A.toInt(), 0xFFFF7A18.toInt(), 0xFFF5C518.toInt(), 0xFF38EF7D.toInt(), 0xFF00C6FF.toInt(),
    0xFF5B7CFF.toInt(), 0xFF9B5CFF.toInt(), 0xFFE94057.toInt(), 0xFFEEF2F3.toInt(),
    0xFF00E5C8.toInt(), 0xFFB5E61D.toInt(), 0xFFFF8FB8.toInt(), 0xFF7A5CFF.toInt()
)

/**
 * Avatar on a halo: a larger disc behind the picture holding anime art, a gradient preset, or a soft glow in the
 * profile colours, with a sweep ring around the avatar. The avatar itself is [avatar] dp; the halo adds 44 dp.
 */
@Composable
fun AvatarStage(profile: UserProfile, avatar: Dp, modifier: Modifier = Modifier) {
    val (c1, c2) = profileColors(profile, rememberAvatarGlow(profile))
    val round = profile.avatarShape == 0
    val halo = avatar + 44.dp
    val haloShape = if (round) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(30)
    Box(modifier.size(halo), Alignment.Center) {
        Box(
            Modifier.size(halo).clip(haloShape).background(
                BannerStyles.getOrNull(profile.avatarBgStyle)?.let { Brush.linearGradient(listOf(it.from, it.to)) }
                    ?: Brush.radialGradient(listOf(c1.copy(alpha = 0.45f), Color.Transparent))
            )
        ) {
            if (profile.avatarBgUrl.isNotBlank()) {
                coil.compose.AsyncImage(profile.avatarBgUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)))))
            }
        }
        ProfilePic(profile, avatar, circle = round, ring = true)
    }
}

/** Profile header backdrop: anime banner art or a gradient, fading into [fade] (normally the screen background) at the bottom. */
@Composable
fun ProfileBanner(profile: UserProfile, modifier: Modifier = Modifier, fade: Color = MaterialTheme.colorScheme.background, fadeStrength: Float = 1f) {
    val (from, to) = bannerColors(profile, rememberAvatarGlow(profile))
    Box(modifier.background(Brush.linearGradient(listOf(from, to)))) {
        if (profile.bannerUrl.isNotBlank()) coil.compose.AsyncImage(
            profile.bannerUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.25f * fadeStrength),
                    0.45f to Color.Transparent,
                    1f to fade.copy(alpha = fadeStrength)
                )
            )
        )
    }
}
