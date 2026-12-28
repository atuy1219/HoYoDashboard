package com.atuy.hoyodashboard.ui.theme

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.atuy.hoyodashboard.api.Game

object HoYoColors {
    val Background = Color(0xFF0B0F1A)
    val Surface = Color(0xFF131A2B)
    val SurfaceElevated = Color(0xFF1A2338)
    val SurfaceSubtle = Color(0xFF1E2942)
    val Border = Color(0x1FFFFFFF)
    val BorderStrong = Color(0x33FFFFFF)

    val TextPrimary = Color(0xFFF3F6FC)
    val TextSecondary = Color(0xFF9BA7C0)
    val TextMuted = Color(0xFF6B7894)

    val BrandPrimary = Color(0xFF8EA8FF)
    val BrandSecondary = Color(0xFFC084FC)

    val Success = Color(0xFF34D399)
    val SuccessBg = Color(0x2234D399)
    val Warning = Color(0xFFFBBF24)
    val WarningBg = Color(0x24FBBF24)
    val Danger = Color(0xFFF87171)
    val DangerBg = Color(0x24F87171)
}

data class GameVisualTheme(
    val accent: Color,
    val accentSecondary: Color,
    val cardTint: Color,
    val badgeBg: Color,
    val icon: ImageVector,
    val monogram: String
)

fun Game.visualTheme(): GameVisualTheme = when (this) {
    Game.GENSHIN -> GameVisualTheme(
        accent = Color(0xFFE9C46A),
        accentSecondary = Color(0xFF4CC9B0),
        cardTint = Color(0x28E9C46A),
        badgeBg = Color(0x33E9C46A),
        icon = Icons.Rounded.AutoAwesome,
        monogram = "GI"
    )
    Game.STAR_RAIL -> GameVisualTheme(
        accent = Color(0xFF8EA8FF),
        accentSecondary = Color(0xFFC084FC),
        cardTint = Color(0x288EA8FF),
        badgeBg = Color(0x338EA8FF),
        icon = Icons.Rounded.RocketLaunch,
        monogram = "SR"
    )
    Game.ZZZ -> GameVisualTheme(
        accent = Color(0xFFC8F731),
        accentSecondary = Color(0xFFFF8C42),
        cardTint = Color(0x24C8F731),
        badgeBg = Color(0x2EC8F731),
        icon = Icons.Rounded.Bolt,
        monogram = "ZZZ"
    )
    Game.HONKAI -> GameVisualTheme(
        accent = Color(0xFF60A5FA),
        accentSecondary = Color(0xFFF472B6),
        cardTint = Color(0x2660A5FA),
        badgeBg = Color(0x3060A5FA),
        icon = Icons.Rounded.Shield,
        monogram = "HI3"
    )
    Game.TOT -> GameVisualTheme(
        accent = Color(0xFFF9A8D4),
        accentSecondary = Color(0xFFFDE68A),
        cardTint = Color(0x24F9A8D4),
        badgeBg = Color(0x30F9A8D4),
        icon = Icons.Rounded.Favorite,
        monogram = "ToT"
    )
}

private val HoYoDarkScheme = darkColorScheme(
    primary = HoYoColors.BrandPrimary,
    onPrimary = Color(0xFF0A1229),
    primaryContainer = Color(0xFF23325C),
    onPrimaryContainer = Color(0xFFDAE2FF),
    secondary = HoYoColors.BrandSecondary,
    onSecondary = Color(0xFF1F0A33),
    background = HoYoColors.Background,
    onBackground = HoYoColors.TextPrimary,
    surface = HoYoColors.Surface,
    onSurface = HoYoColors.TextPrimary,
    surfaceVariant = HoYoColors.SurfaceElevated,
    onSurfaceVariant = HoYoColors.TextSecondary,
    outline = HoYoColors.BorderStrong,
    outlineVariant = HoYoColors.Border,
    error = HoYoColors.Danger,
    onError = Color(0xFF2E0909)
)

private val HoYoTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp
    )
)

@Composable
fun HoYoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = HoYoDarkScheme,
        typography = HoYoTypography,
        content = content
    )
}
