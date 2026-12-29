package com.bharatinfohub.app.ui.theme

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bharatinfohub.app.data.ThemeMode

@Immutable
data class GlassPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val orb1: Color,
    val orb2: Color,
    val orb3: Color,
    val shellFill: Color,
    val tileFill: Color,
    val tileActiveFill: Color,
    val border: Color,
    val accent: Color,
    val accentText: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val success: Color,
    val warning: Color,
    val error: Color
)

private val DarkGlassPalette = GlassPalette(
    isDark = true,
    bgTop = Color(0xFF070C18),
    bgBottom = Color(0xFF0D1528),
    orb1 = Color(0x5238BDF8),
    orb2 = Color(0x4CA855F7),
    orb3 = Color(0x4210B981),
    shellFill = Color(0xB8111A2E),
    tileFill = Color(0x8A18243E),
    tileActiveFill = Color(0x3D38BDF8),
    border = Color(0x2EFFFFFF),
    accent = Color(0xFF38BDF8),
    accentText = Color(0xFF04111D),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFF94A3B8),
    success = Color(0xFF34D399),
    warning = Color(0xFFFBBF24),
    error = Color(0xFFF87171)
)

private val LightGlassPalette = GlassPalette(
    isDark = false,
    bgTop = Color(0xFFEAF3FF),
    bgBottom = Color(0xFFF4F7FB),
    orb1 = Color(0x4738BDF8),
    orb2 = Color(0x3BA855F7),
    orb3 = Color(0x3810B981),
    shellFill = Color(0xCCFFFFFF),
    tileFill = Color(0xB8F8FAFC),
    tileActiveFill = Color(0x290284C7),
    border = Color(0x260F172A),
    accent = Color(0xFF0284C7),
    accentText = Color(0xFFFFFFFF),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    success = Color(0xFF059669),
    warning = Color(0xFFD97706),
    error = Color(0xFFDC2626)
)

val LocalGlass = staticCompositionLocalOf { DarkGlassPalette }
val LocalResContext = staticCompositionLocalOf<Context> {
    error("LocalResContext not provided")
}

@Composable
fun resolveDarkTheme(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun BharatGlassTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    localizedContext: Context = LocalContext.current,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkGlassPalette else LightGlassPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.accentText,
            background = palette.bgTop,
            surface = palette.shellFill,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            error = palette.error
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.accentText,
            background = palette.bgTop,
            surface = palette.shellFill,
            onBackground = palette.textPrimary,
            onSurface = palette.textPrimary,
            error = palette.error
        )
    }
    CompositionLocalProvider(
        LocalGlass provides palette,
        LocalResContext provides localizedContext
    ) {
        MaterialTheme(colorScheme = colorScheme, content = content)
    }
}

@Composable
fun AmbientGlassBackground(content: @Composable BoxScope.() -> Unit) {
    val p = LocalGlass.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(p.bgTop, p.bgBottom)))
            .drawWithCache {
                val c1 = Offset(size.width * 0.12f, size.height * 0.08f)
                val r1 = size.width * 0.65f
                val b1 = Brush.radialGradient(listOf(p.orb1, Color.Transparent), center = c1, radius = r1)

                val c2 = Offset(size.width * 0.92f, size.height * 0.36f)
                val r2 = size.width * 0.60f
                val b2 = Brush.radialGradient(listOf(p.orb2, Color.Transparent), center = c2, radius = r2)

                val c3 = Offset(size.width * 0.35f, size.height * 0.92f)
                val r3 = size.width * 0.58f
                val b3 = Brush.radialGradient(listOf(p.orb3, Color.Transparent), center = c3, radius = r3)

                onDrawBehind {
                    drawCircle(brush = b1, center = c1, radius = r1)
                    drawCircle(brush = b2, center = c2, radius = r2)
                    drawCircle(brush = b3, center = c3, radius = r3)
                }
            }
    ) {
        content()
    }
}

@Composable
fun GlassShell(
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val p = LocalGlass.current
    val shape = RoundedCornerShape(radius)
    Box(
        modifier = modifier
            .clip(shape)
            .background(p.shellFill)
            .border(BorderStroke(1.dp, p.border), shape),
        content = content
    )
}

@Composable
fun GlassTile(
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true,
    radius: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val p = LocalGlass.current
    val shape = RoundedCornerShape(radius)
    val bg = when {
        !enabled -> p.tileFill.copy(alpha = 0.42f)
        active -> p.tileActiveFill
        else -> p.tileFill
    }
    val borderColor = when {
        !enabled -> p.border.copy(alpha = 0.35f)
        active -> p.accent
        else -> p.border
    }
    val mod = modifier
        .clip(shape)
        .background(bg)
        .border(BorderStroke(if (active && enabled) 1.5.dp else 1.dp, borderColor), shape)
        .let { if (onClick != null && enabled) it.clickable(onClick = onClick) else it }
    Box(modifier = mod, content = content)
}

@Composable
fun GlassBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.55f))
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}
