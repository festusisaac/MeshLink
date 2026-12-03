package app.meshlink.ui.theme

import androidx.compose.ui.graphics.Color
import app.meshlink.model.AlertCategory

/** MeshLink palette, taken from the design canvas. */
object MeshColors {
    val Ground = Color(0xFFF8F5EC)
    val Surface = Color(0xFFFFFFFF)
    val Ink = Color(0xFF15201B)
    val InkSoft = Color(0xFF4B544F)
    val Muted = Color(0xFF5A635E)
    val Border = Color(0xFFE3DFD6)
    val BorderStrong = Color(0xFFD9D4C9)
    val Divider = Color(0xFFEFECE5)
    val Sand = Color(0xFFECE8DF)

    val Primary = Color(0xFF1F4FBF)
    val PrimarySoft = Color(0xFFE8EEFB)
    val Danger = Color(0xFFA3261C)
    val DangerSoft = Color(0xFFFBE4E1)
    val Amber = Color(0xFF8A5A0B)

    val Night = Color(0xFF15201B)
    val NightTile = Color(0xFF24302B)
    val NightBorder = Color(0xFF4B5A53)
    val NightMuted = Color(0xFFC9D1CC)
    val NightAccent = Color(0xFF7FA2F0)

    val LogoBlue = Color(0xFF2859C5)
    val LogoInk = Color(0xFF101820)
    val SignalLime = Color(0xFFD5F36A)
    val OffWhite = Color(0xFFF3F5EF)

    val MapGround = Color(0xFFFBFAF7)
    val MapLink = Color(0xFFE1DCD1)
    val MapIdle = Color(0xFFB8B2A6)
    val LogText = Color(0xFF2B3530)
}

/** Badge colours for one alert category. */
data class CategoryColors(val foreground: Color, val background: Color)

/** Colours for each [AlertCategory]. */
fun AlertCategory.colors(): CategoryColors = when (this) {
    AlertCategory.EMERGENCY -> CategoryColors(Color(0xFFA3261C), Color(0xFFFBE4E1))
    AlertCategory.HEALTH -> CategoryColors(Color(0xFF6A3FA8), Color(0xFFEEE7F8))
    AlertCategory.MARKET -> CategoryColors(Color(0xFF8A5A0B), Color(0xFFFCEFD6))
    AlertCategory.GENERAL -> CategoryColors(Color(0xFF3B4A63), Color(0xFFE6EAF2))
}

/** Display name for each [AlertCategory]. */
val AlertCategory.label: String
    get() = when (this) {
        AlertCategory.EMERGENCY -> "Emergency"
        AlertCategory.HEALTH -> "Health"
        AlertCategory.MARKET -> "Market"
        AlertCategory.GENERAL -> "General"
    }
