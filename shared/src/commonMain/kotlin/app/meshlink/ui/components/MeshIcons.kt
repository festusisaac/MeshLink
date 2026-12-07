package app.meshlink.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import app.meshlink.model.AlertCategory

/**
 * Line icons from the design, drawn on a 24-unit grid. Tint them with `Icon(tint = …)`.
 */
object MeshIcons {
    val Bell = icon("bell", "M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15L6 16z", "M10 20a2 2 0 0 0 4 0")
    val Chat = icon("chat", "M4 5h16v11H9l-5 4V5z")
    val Network = icon(
        "network",
        circle(5f, 12f, 2.5f),
        circle(19f, 5f, 2.5f),
        circle(19f, 19f, 2.5f),
        "M7.3 10.9 16.7 6.1M7.3 13.1l9.4 4.8",
    )
    val Plus = icon("plus", "M12 5v14M5 12h14", strokeWidth = 2.4f)
    val Emergency = icon("emergency", "M12 3 2 20h20L12 3z", "M12 10v4M12 17h.01", strokeWidth = 2.2f)
    val Health = icon("health", roundedRect(3f, 3f, 18f, 18f, 5f), "M12 8v8M8 12h8", strokeWidth = 2.2f)
    val Market = icon("market", "M5 8h14l-1 12H6L5 8z", "M9 8V6a3 3 0 0 1 6 0v2", strokeWidth = 2.2f)
    val General = icon("general", "M4 5h16v11H9l-5 4V5z", strokeWidth = 2.2f)
    val Back = icon("back", "M15 5l-7 7 7 7")
    val Close = icon("close", "M6 6l12 12M18 6 6 18")
    val Send = icon("send", "M4 12l16-8-6 16-3-7-7-1z", strokeWidth = 2.2f)
    val Check = icon("check", "M5 12l5 5 9-10", strokeWidth = 2.6f)
    val Clock = icon("clock", circle(12f, 12f, 9f), "M12 7v5l3 2", strokeWidth = 2.2f)
    val Info = icon("info", circle(12f, 12f, 9f), "M12 11v6M12 7.5h.01")
    val Radar = icon(
        "radar",
        circle(12f, 12f, 2f),
        "M8.5 8.5a5 5 0 0 0 0 7M15.5 8.5a5 5 0 0 1 0 7M5.6 5.6a9 9 0 0 0 0 12.8M18.4 5.6a9 9 0 0 1 0 12.8",
    )
    val Bluetooth = icon("bluetooth", "M7 7l10 10-5 4V3l5 4L7 17")
    val Location = icon("location", "M12 21s-7-6.2-7-11a7 7 0 0 1 14 0c0 4.8-7 11-7 11z", circle(12f, 10f, 2.5f))
    val Monitor = icon("monitor", roundedRect(3f, 4f, 18f, 12f, 2f), "M8 20h8M12 16v4")
    val Paperclip = icon(
        "paperclip",
        "M20 11.5l-7.8 7.8a5 5 0 0 1-7.1-7.1l8.5-8.5a3.3 3.3 0 0 1 4.7 4.7l-8.5 8.5a1.7 1.7 0 0 1-2.4-2.4l7.8-7.8",
    )
    val File = icon("file", "M6 3h8l5 5v13H6V3z", "M14 3v5h5")
    val Download = icon("download", "M12 4v11M7 10l5 5 5-5M5 20h14")

    /** The icon shown with each alert category. */
    fun forCategory(category: AlertCategory): ImageVector = when (category) {
        AlertCategory.EMERGENCY -> Emergency
        AlertCategory.HEALTH -> Health
        AlertCategory.MARKET -> Market
        AlertCategory.GENERAL -> General
    }
}

private fun icon(name: String, vararg paths: String, strokeWidth: Float = 2f): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        paths.forEach { data ->
            addPath(
                pathData = addPathNodes(data),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

private fun circle(cx: Float, cy: Float, r: Float): String =
    "M${cx - r},${cy}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0"

private fun roundedRect(x: Float, y: Float, w: Float, h: Float, r: Float): String =
    "M${x + r},${y}h${w - 2 * r}a$r,$r 0 0 1 $r,${r}v${h - 2 * r}a$r,$r 0 0 1 -$r,${r}" +
        "h${-(w - 2 * r)}a$r,$r 0 0 1 -$r,-${r}v${-(h - 2 * r)}a$r,$r 0 0 1 $r,-${r}z"
