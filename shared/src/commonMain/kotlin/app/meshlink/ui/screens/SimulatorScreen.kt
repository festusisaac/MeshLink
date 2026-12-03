package app.meshlink.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.meshlink.sim.SimState
import app.meshlink.sim.Simulator
import app.meshlink.ui.components.ButtonKind
import app.meshlink.ui.components.MeshButton
import app.meshlink.ui.components.StatTile
import app.meshlink.ui.components.meshCard
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme
import app.meshlink.util.epochMillis
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.math.roundToInt

private val SpreadHalo = Color(0x2E1F4FBF)
private const val MIN_RANGE = 60f
private const val MAX_RANGE = 240f
private const val RANGE_STEP = 10f
private val CONTROLS_WIDTH = 300.dp
private val MAP_INSET = 16.dp

/**
 * Desktop simulator: virtual phones, each running a real [app.meshlink.engine.MeshEngine],
 * wander a village while an alert spreads between them.
 */
@Composable
fun SimulatorScreen() {
    val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    val simulator = remember { Simulator(parentScope = scope, clock = ::epochMillis) }
    DisposableEffect(simulator) {
        simulator.start()
        onDispose {
            simulator.close()
            scope.cancel()
        }
    }
    val state by simulator.state.collectAsState()
    SimulatorContent(
        state = state,
        onSend = simulator::sendAlertFromRandomNode,
        onReset = simulator::reset,
        onRange = simulator::setRange,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SimulatorContent(
    state: SimState,
    onSend: () -> Unit,
    onReset: () -> Unit,
    onRange: (Float) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column {
            Text("Mesh simulator", style = MeshTheme.type.display30.copy(letterSpacing = MeshTheme.type.display28.letterSpacing))
            Text(
                "${state.nodes.size} virtual phones in a village, each running the same mesh engine as the real app.",
                style = MeshTheme.type.body15.copy(color = MeshColors.Muted),
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            maxItemsInEachRow = 2,
        ) {
            VillageMap(state, Modifier.weight(1f).widthIn(min = 520.dp).height(540.dp))
            Controls(state, onSend, onReset, onRange, Modifier.width(CONTROLS_WIDTH))
        }
    }
}

@Composable
private fun VillageMap(state: SimState, modifier: Modifier) {
    Box(
        modifier
            .meshCard(radius = 18.dp, background = MeshColors.MapGround)
            .semantics { contentDescription = "Village map" },
    ) {
        // Inset so nodes at the edge of the village are drawn whole.
        Canvas(Modifier.fillMaxSize().padding(MAP_INSET)) {
            val sx = size.width / state.width
            val sy = size.height / state.height
            fun at(index: Int) = state.nodes[index].let { Offset(it.x * sx, it.y * sy) }
            val thin = 1.2.dp.toPx()
            val thick = 2.dp.toPx()
            state.links.forEach { (a, b) ->
                val spread = state.nodes[a].hasAlert && state.nodes[b].hasAlert
                drawLine(
                    color = if (spread) MeshColors.Primary else MeshColors.MapLink,
                    start = at(a),
                    end = at(b),
                    strokeWidth = if (spread) thick else thin,
                )
            }
            val radius = 7.dp.toPx()
            state.nodes.forEachIndexed { index, node ->
                val centre = at(index)
                when {
                    node.isOrigin -> {
                        drawCircle(MeshColors.Danger, radius + 4.dp.toPx(), centre)
                        drawCircle(MeshColors.Surface, radius, centre)
                    }
                    node.hasAlert -> {
                        drawCircle(SpreadHalo, radius + 3.dp.toPx(), centre)
                        drawCircle(MeshColors.Primary, radius, centre)
                    }
                    else -> drawCircle(MeshColors.MapIdle, radius, centre)
                }
            }
        }
        Legend(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 14.dp))
    }
}

@Composable
private fun Legend(modifier: Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MeshColors.Surface.copy(alpha = 0.92f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LegendItem("Sender") {
            Box(Modifier.size(16.dp).clip(CircleShape).background(MeshColors.Danger).padding(3.dp)) {
                Box(Modifier.fillMaxSize().clip(CircleShape).background(MeshColors.Surface))
            }
        }
        LegendItem("Has the alert") { Box(Modifier.size(10.dp).clip(CircleShape).background(MeshColors.Primary)) }
        LegendItem("Not yet") { Box(Modifier.size(10.dp).clip(CircleShape).background(MeshColors.MapIdle)) }
    }
}

@Composable
private fun LegendItem(label: String, swatch: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        swatch()
        Text(label, style = MeshTheme.type.caption12.copy(color = MeshColors.InkSoft))
    }
}

@Composable
private fun Controls(
    state: SimState,
    onSend: () -> Unit,
    onReset: () -> Unit,
    onRange: (Float) -> Unit,
    modifier: Modifier,
) {
    val stats = state.stats
    Column(modifier.meshCard(radius = 18.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        MeshButton(
            "Send alert from random phone",
            onClick = onSend,
            height = 52.dp,
            radius = 12.dp,
            textStyle = MeshTheme.type.label15,
            modifier = Modifier.fillMaxWidth(),
        )
        MeshButton(
            "Reset",
            onClick = onReset,
            kind = ButtonKind.Quiet,
            height = 44.dp,
            radius = 12.dp,
            textStyle = MeshTheme.type.label14,
            modifier = Modifier.fillMaxWidth(),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Radio range", style = MeshTheme.type.label14)
                Text("${state.range.roundToInt()} m", style = MeshTheme.type.body14.copy(color = MeshColors.Muted))
            }
            val slider = rememberSliderState(
                value = state.range.coerceIn(MIN_RANGE, MAX_RANGE),
                steps = ((MAX_RANGE - MIN_RANGE) / RANGE_STEP).toInt() - 1,
                trackRange = MIN_RANGE..MAX_RANGE,
            )
            val sliderColors = SliderDefaults.colors(
                thumbColor = MeshColors.Primary,
                activeTrackColor = MeshColors.Primary,
                inactiveTrackColor = MeshColors.BorderStrong,
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            )
            Slider(
                state = slider,
                onValueChange = { value ->
                    slider.value = value
                    onRange(value)
                },
                colors = sliderColors,
                thumb = { Box(Modifier.size(20.dp).clip(CircleShape).background(MeshColors.Primary)) },
                track = { sliderState ->
                    SliderDefaults.Track(
                        sliderState = sliderState,
                        modifier = Modifier.height(4.dp),
                        colors = sliderColors,
                        drawStopIndicator = null,
                        thumbTrackGapSize = 0.dp,
                        trackInsideCornerSize = 0.dp,
                    )
                },
                modifier = Modifier.semantics { contentDescription = "Radio range" },
            )
            Text("Shorter range = more hops needed.", style = MeshTheme.type.caption12.copy(color = MeshColors.Muted))
        }

        val total = state.nodes.size
        val reached = stats?.reached ?: 0
        val tiles = listOf(
            "Reached" to "$reached/$total",
            "Coverage" to "${if (total == 0) 0 else reached * 100 / total}%",
            "Current hop" to (stats?.maxHops ?: 0).toString(),
            "Avg hops" to (stats?.averageHops?.let { (it * 10).roundToInt() / 10.0 }?.toString() ?: "–"),
        )
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            tiles.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { (caption, value) ->
                        StatTile(value, caption, captionFirst = true, modifier = Modifier.weight(1f).padding(0.dp))
                    }
                }
            }
        }
        Text(
            "Phones out of range keep waiting. In the real app they get the alert later, when someone walks past.",
            style = MeshTheme.type.body13.copy(color = MeshColors.InkSoft),
        )
    }
}
