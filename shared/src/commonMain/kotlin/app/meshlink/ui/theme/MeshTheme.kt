package app.meshlink.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.meshlink.resources.Res
import app.meshlink.resources.inter_medium
import app.meshlink.resources.inter_regular
import app.meshlink.resources.inter_semibold
import app.meshlink.resources.jetbrains_mono_medium
import app.meshlink.resources.jetbrains_mono_regular
import app.meshlink.resources.space_grotesk_bold
import app.meshlink.resources.space_grotesk_medium
import org.jetbrains.compose.resources.Font

/** The text styles the design uses, named by role and size. */
@Immutable
data class MeshTypography(
    val brand: TextStyle,
    val display32: TextStyle,
    val display30: TextStyle,
    val display28: TextStyle,
    val title18: TextStyle,
    val stat30: TextStyle,
    val stat24: TextStyle,
    val stat22: TextStyle,
    val body16: TextStyle,
    val body15: TextStyle,
    val body14: TextStyle,
    val body13: TextStyle,
    val label16: TextStyle,
    val label15: TextStyle,
    val label14: TextStyle,
    val label13: TextStyle,
    val caption12: TextStyle,
    val captionStrong12: TextStyle,
    val mono36: TextStyle,
    val monoLog: TextStyle,
)

private val LocalMeshTypography = staticCompositionLocalOf<MeshTypography> {
    error("MeshTheme is missing")
}

/** Access to the MeshLink text styles inside [MeshTheme]. */
object MeshTheme {
    val type: MeshTypography
        @Composable get() = LocalMeshTypography.current
}

/** Applies MeshLink's colours and fonts (Inter, Space Grotesk, JetBrains Mono). */
@Composable
fun MeshTheme(content: @Composable () -> Unit) {
    val inter = FontFamily(
        Font(Res.font.inter_regular, FontWeight.Normal),
        Font(Res.font.inter_medium, FontWeight.Medium),
        Font(Res.font.inter_semibold, FontWeight.SemiBold),
    )
    val grotesk = FontFamily(
        Font(Res.font.space_grotesk_medium, FontWeight.Medium),
        Font(Res.font.space_grotesk_bold, FontWeight.Bold),
    )
    val mono = FontFamily(
        Font(Res.font.jetbrains_mono_regular, FontWeight.Normal),
        Font(Res.font.jetbrains_mono_medium, FontWeight.Medium),
    )
    val type = remember(inter, grotesk, mono) { meshTypography(inter, grotesk, mono) }
    val colors = lightColorScheme(
        primary = MeshColors.Primary,
        onPrimary = MeshColors.Surface,
        background = MeshColors.Ground,
        onBackground = MeshColors.Ink,
        surface = MeshColors.Surface,
        onSurface = MeshColors.Ink,
        error = MeshColors.Danger,
        outline = MeshColors.BorderStrong,
    )
    val base = Typography()
    val material = Typography(
        bodyLarge = type.body16,
        bodyMedium = type.body14,
        bodySmall = type.caption12,
        labelLarge = type.label14,
        labelMedium = type.label13,
        labelSmall = type.caption12,
        titleMedium = base.titleMedium.copy(fontFamily = inter),
    )
    CompositionLocalProvider(LocalMeshTypography provides type) {
        MaterialTheme(colorScheme = colors, typography = material, content = content)
    }
}

private fun meshTypography(inter: FontFamily, grotesk: FontFamily, mono: FontFamily): MeshTypography {
    fun display(size: Int, weight: FontWeight = FontWeight.Bold, spacing: Double = 0.0, lineHeight: Double? = null) =
        TextStyle(
            fontFamily = grotesk,
            fontWeight = weight,
            fontSize = size.sp,
            letterSpacing = spacing.em,
            lineHeight = lineHeight?.let { (size * it).sp } ?: TextStyle.Default.lineHeight,
            color = MeshColors.Ink,
        )

    fun text(size: Double, weight: FontWeight = FontWeight.Normal, lineHeight: Double? = null) = TextStyle(
        fontFamily = inter,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = lineHeight?.let { (size * it).sp } ?: TextStyle.Default.lineHeight,
        color = MeshColors.Ink,
    )

    return MeshTypography(
        brand = display(20),
        display32 = display(32, spacing = -0.02, lineHeight = 1.1),
        display30 = display(30, spacing = -0.02, lineHeight = 1.12),
        display28 = display(28, spacing = -0.01),
        title18 = display(18),
        stat30 = display(30),
        stat24 = display(24),
        stat22 = display(22),
        body16 = text(16.0, lineHeight = 1.5),
        body15 = text(15.0, lineHeight = 1.45),
        body14 = text(14.0, lineHeight = 1.45),
        body13 = text(13.0, lineHeight = 1.45),
        label16 = text(16.0, FontWeight.SemiBold),
        label15 = text(15.0, FontWeight.SemiBold),
        label14 = text(14.0, FontWeight.SemiBold),
        label13 = text(13.0, FontWeight.SemiBold),
        caption12 = text(12.0),
        captionStrong12 = text(12.0, FontWeight.SemiBold),
        mono36 = TextStyle(fontFamily = mono, fontWeight = FontWeight.Medium, fontSize = 36.sp, color = MeshColors.Surface),
        monoLog = TextStyle(fontFamily = mono, fontSize = 12.5.sp, lineHeight = 22.5.sp, color = MeshColors.LogText),
    )
}
