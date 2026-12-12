package com.omeronur.sayfa.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Göz yormayan palet: saf beyaz ve saf siyah yok; metin sıcak kırık beyaz. */
val Ink = Color(0xFFE9E3DA)
val InkSoft = Color(0xFFB2AAA3)
val InkFaint = Color(0xFF7D7670)
val Base = Color(0xFF0E0C10)
val Danger = Color(0xFFE88A8A)
val Good = Color(0xFF8FD6B4)

fun hsl(c: Color): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(c.toArgb(), it) }

/** Kitap renginden türeyen tema renkleri. */
data class Tint(val accent: Color, val top: Color, val bottom: Color, val glass: Color) {
    companion object {
        fun of(argb: Int): Tint {
            val hsv = FloatArray(3); android.graphics.Color.colorToHSV(argb, hsv)
            val h = hsv[0]; val s = hsv[1].coerceIn(0.25f, 0.6f)
            fun c(sat: Float, v: Float) = Color(android.graphics.Color.HSVToColor(floatArrayOf(h, sat, v)))
            return Tint(accent = c(s * 0.75f, 0.88f), top = c(s * 0.7f, 0.22f), bottom = c(s * 0.5f, 0.07f), glass = c(s * 0.4f, 0.9f))
        }
        val Default = of(0xFF6E5A8A.toInt())
    }
}

val LocalTint = staticCompositionLocalOf { Tint.Default }

@Composable
fun SayfaTheme(tint: Tint = Tint.Default, content: @Composable () -> Unit) {
    val accent by animateColorAsState(tint.accent, tween(600), label = "a")
    val top by animateColorAsState(tint.top, tween(600), label = "t")
    val bottom by animateColorAsState(tint.bottom, tween(600), label = "b")
    val t = Tint(accent, top, bottom, tint.glass)
    CompositionLocalProvider(LocalTint provides t) {
        MaterialTheme(
            colorScheme = darkColorScheme(primary = accent, background = Base, surface = Color(0xFF1A171D), onSurface = Ink, onBackground = Ink),
            content = content,
        )
    }
}

/** Kitap renginden koyuya akan sakin gradyan arka plan. */
@Composable
fun GradientBackground(content: @Composable BoxScope.() -> Unit) {
    val t = LocalTint.current
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(t.top, t.bottom, Base))),
        content = content,
    )
}

fun Modifier.glass(shape: Shape = RoundedCornerShape(20.dp)): Modifier = this
    .clip(shape)
    .background(Color.Black.copy(alpha = 0.18f))
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.075f), Color.White.copy(alpha = 0.035f))))
    .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.03f))), shape)

@Composable
fun Card(modifier: Modifier = Modifier, corner: Dp = 20.dp, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    var m = modifier.glass(RoundedCornerShape(corner))
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(16.dp), content = content)
}

@Composable
fun Pill(text: String, selected: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val a = LocalTint.current.accent
    Text(
        text, color = if (selected) Base else Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50))
            .then(if (selected) Modifier.background(a) else Modifier.glass(RoundedCornerShape(50)))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
fun Button(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val t = LocalTint.current
    Box(
        modifier.clip(RoundedCornerShape(16.dp))
            .background(if (enabled) Brush.linearGradient(listOf(t.accent, t.accent.copy(alpha = 0.75f))) else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.08f))))
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (enabled) Base else InkFaint, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1) }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.glass(RoundedCornerShape(16.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (enabled) Ink else InkFaint, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1) }
}

@Composable
fun RoundIcon(icon: ImageVector, desc: String, size: Dp = 42.dp, onClick: () -> Unit) {
    Box(Modifier.size(size).glass(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = Ink, modifier = Modifier.size(size * 0.47f))
    }
}

@Composable
fun RoundText(text: String, size: Dp = 42.dp, highlighted: Boolean = false, onClick: () -> Unit) {
    val a = LocalTint.current.accent
    Box(
        Modifier.size(size).clip(CircleShape).then(if (highlighted) Modifier.background(a) else Modifier.glass(CircleShape)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (highlighted) Base else Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}

@Composable
fun Section(text: String, modifier: Modifier = Modifier) =
    Text(text.uppercase(java.util.Locale("tr")), color = InkFaint, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp, modifier = modifier)

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = LocalTint.current.accent, unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
    focusedTextColor = Ink, unfocusedTextColor = Ink, cursorColor = LocalTint.current.accent,
    focusedLabelColor = LocalTint.current.accent, unfocusedLabelColor = InkSoft,
    focusedContainerColor = Color.White.copy(alpha = 0.05f), unfocusedContainerColor = Color.White.copy(alpha = 0.03f),
)

/** Logo: kıvrık köşeli sayfa + kitap ayracı, kitap rengine göre gradyan. */
@Composable
fun Logo(size: Dp) {
    val t = LocalTint.current
    androidx.compose.foundation.Canvas(Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val pw = w * 0.62f; val ph = h * 0.8f
        val l = (w - pw) / 2; val tp = (h - ph) / 2
        val fold = pw * 0.28f
        val page = androidx.compose.ui.graphics.Path().apply {
            moveTo(l + pw * 0.12f, tp)
            lineTo(l + pw - fold, tp)
            lineTo(l + pw, tp + fold)
            lineTo(l + pw, tp + ph - pw * 0.12f)
            quadraticTo(l + pw, tp + ph, l + pw - pw * 0.12f, tp + ph)
            lineTo(l + pw * 0.12f, tp + ph)
            quadraticTo(l, tp + ph, l, tp + ph - pw * 0.12f)
            lineTo(l, tp + pw * 0.12f)
            quadraticTo(l, tp, l + pw * 0.12f, tp)
            close()
        }
        drawPath(page, Brush.linearGradient(listOf(t.accent, t.accent.copy(alpha = 0.55f)), androidx.compose.ui.geometry.Offset(l, tp), androidx.compose.ui.geometry.Offset(l + pw, tp + ph)))
        val corner = androidx.compose.ui.graphics.Path().apply {
            moveTo(l + pw - fold, tp); lineTo(l + pw - fold, tp + fold * 0.8f)
            quadraticTo(l + pw - fold, tp + fold, l + pw - fold * 0.8f, tp + fold); lineTo(l + pw, tp + fold); close()
        }
        drawPath(corner, Color.White.copy(alpha = 0.55f))
        val rx = l + pw * 0.3f; val rw = pw * 0.16f
        val ribbon = androidx.compose.ui.graphics.Path().apply {
            moveTo(rx, tp); lineTo(rx + rw, tp); lineTo(rx + rw, tp + ph * 0.46f)
            lineTo(rx + rw / 2, tp + ph * 0.38f); lineTo(rx, tp + ph * 0.46f); close()
        }
        drawPath(ribbon, Base.copy(alpha = 0.75f))
        listOf(0.6f, 0.7f, 0.8f).forEach { f ->
            drawLine(Base.copy(alpha = 0.35f), androidx.compose.ui.geometry.Offset(l + pw * 0.2f, tp + ph * f),
                androidx.compose.ui.geometry.Offset(l + pw * (if (f == 0.8f) 0.55f else 0.8f), tp + ph * f), strokeWidth = h * 0.035f,
                cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}
