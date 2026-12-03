package app.meshlink.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme

private val Nodes = listOf(
    Offset(22f, 30f), Offset(47f, 14f), Offset(76f, 25f), Offset(86f, 54f), Offset(66f, 80f),
    Offset(38f, 86f), Offset(15f, 62f), Offset(54f, 46f), Offset(34f, 58f),
)
private const val SIGNAL = 2
private const val CENTRE = 7

/** Fifteen links between the nine nodes, by index into [Nodes]. */
private val Links = listOf(
    0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6, 6 to 0,
    7 to 1, 7 to 2, 7 to 3, 7 to 8, 8 to 0, 8 to 6, 8 to 5, 8 to 4,
)

/**
 * The MeshLink symbol: nine devices, fifteen links, one lime node for the arriving signal.
 *
 * @param heavy the thicker cut used at small sizes (below about 64 dp) and in app icons.
 */
@Composable
fun MeshSymbol(
    size: Dp,
    modifier: Modifier = Modifier,
    heavy: Boolean = true,
    color: Color = MeshColors.LogoBlue,
    hole: Color = MeshColors.OffWhite,
    signalOutline: Color? = MeshColors.LogoInk,
) {
    Canvas(modifier.size(size)) {
        val scale = this.size.minDimension / 100f
        val stroke = (if (heavy) 4.2f else 2.4f) * scale
        val nodeRadius = (if (heavy) 6.2f else 4.6f) * scale
        val signalRadius = (if (heavy) 6.8f else 5.2f) * scale
        val centreRadius = (if (heavy) 9f else 7f) * scale
        fun point(index: Int) = Nodes[index] * scale

        Links.forEach { (a, b) ->
            drawLine(color, point(a), point(b), strokeWidth = stroke, cap = StrokeCap.Round)
        }
        Nodes.indices.forEach { index ->
            when (index) {
                SIGNAL -> {
                    drawCircle(MeshColors.SignalLime, signalRadius, point(index))
                    signalOutline?.let { drawCircle(it, signalRadius, point(index), style = Stroke(1.6f * scale)) }
                }
                CENTRE -> {
                    drawCircle(color, centreRadius, point(index))
                    drawCircle(hole, centreRadius * 0.38f, point(index))
                }
                else -> drawCircle(color, nodeRadius, point(index))
            }
        }
    }
}

/** Symbol plus the "MeshLink" wordmark, as in the app headers. */
@Composable
fun MeshWordmark(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MeshSymbol(size = 28.dp)
        Text("MeshLink", style = MeshTheme.type.brand)
    }
}
