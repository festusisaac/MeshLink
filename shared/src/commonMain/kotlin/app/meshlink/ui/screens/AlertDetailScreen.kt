package app.meshlink.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.meshlink.model.MeshMessage
import app.meshlink.ui.RouteRole
import app.meshlink.ui.RouteStop
import app.meshlink.ui.components.AttachmentActions
import app.meshlink.ui.components.AttachmentView
import app.meshlink.ui.components.Avatar
import app.meshlink.ui.components.CategoryBadge
import app.meshlink.ui.components.IconTapTarget
import app.meshlink.ui.components.InfoNote
import app.meshlink.ui.components.MeshIcons
import app.meshlink.ui.components.SectionLabel
import app.meshlink.ui.components.StatTile
import app.meshlink.ui.components.meshCard
import app.meshlink.ui.hops
import app.meshlink.ui.hopsLeft
import app.meshlink.ui.phones
import app.meshlink.ui.relativeTime
import app.meshlink.ui.rememberNow
import app.meshlink.ui.routeStops
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme
import app.meshlink.ui.theme.colors
import app.meshlink.util.formatClockTime

/**
 * One alert and the chain of phones that carried it here: the sender, every relay, then you.
 *
 * @param handedTo for an alert this phone sent: how many phones it was handed to directly.
 * @param hopLimit the most hops any message may travel from its sender.
 */
@Composable
fun AlertDetailScreen(
    message: MeshMessage,
    myNodeId: String,
    handedTo: Int,
    hopLimit: Int,
    onBack: () -> Unit,
    attachments: AttachmentActions = AttachmentActions.None,
) {
    val now = rememberNow()
    val mine = message.senderId == myNodeId
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconTapTarget(MeshIcons.Back, "Back", onBack, Modifier.offset(x = (-10).dp))
                Text("Alert", style = MeshTheme.type.title18, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.size(44.dp))
            }

            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AlertSummary(message, mine, now, attachments)
                SectionLabel(if (mine) "Where it went" else "How it reached you")
                RouteCard(message, mine, handedTo)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val tile = Modifier.weight(1f).meshCard(radius = 12.dp)
                    if (mine) {
                        StatTile(handedTo.toString(), "Handed to directly", tile, background = MeshColors.Surface)
                    } else {
                        val caption = if (message.hops == 1) "Hop to reach you" else "Hops to reach you"
                        StatTile(message.hops.toString(), caption, tile, background = MeshColors.Surface)
                    }
                    StatTile(message.hopsLeft(mine).toString(), "More hops it can travel", tile, background = MeshColors.Surface)
                }
                InfoNote(
                    "Every phone keeps the alert and hands it to anyone it meets, up to $hopLimit hops " +
                        "from the sender. Phones that were out of range get it later, when someone walks past.",
                )
            }
        }
    }
}

@Composable
private fun AlertSummary(message: MeshMessage, mine: Boolean, now: Long, attachments: AttachmentActions) {
    Column(
        Modifier.fillMaxWidth().meshCard().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            message.category?.let { CategoryBadge(it) }
            Text(
                "${relativeTime(message.createdAt, now)} · ${formatClockTime(message.createdAt)}",
                style = MeshTheme.type.caption12.copy(color = MeshColors.Muted),
            )
        }
        if (message.attachment?.name != message.body) Text(message.body, style = MeshTheme.type.body16)
        message.attachment?.let { AttachmentView(it, attachments) }
        Text(
            buildAnnotatedString {
                append("From ")
                withStyle(SpanStyle(color = MeshColors.Ink, fontWeight = FontWeight.SemiBold)) {
                    append(if (mine) "you" else message.senderName)
                }
            },
            style = MeshTheme.type.caption12.copy(color = MeshColors.Muted),
        )
    }
}

@Composable
private fun RouteCard(message: MeshMessage, mine: Boolean, handedTo: Int) {
    val stops = message.routeStops(mine)
    val accent = message.category?.colors()
    Column(Modifier.fillMaxWidth().meshCard().padding(horizontal = 16.dp, vertical = 14.dp)) {
        stops.forEachIndexed { index, stop ->
            val (caption, look) = when (stop.role) {
                RouteRole.Sender -> (if (mine) "Sent from this phone" else "Wrote the alert") to StopLook(
                    background = accent?.background ?: MeshColors.Sand,
                    foreground = accent?.foreground ?: MeshColors.Ink,
                )
                RouteRole.Relay -> "Passed it on · hop $index" to StopLook(MeshColors.Sand, MeshColors.InkSoft)
                RouteRole.You -> "Reached this phone · hop $index" to StopLook(MeshColors.Primary, MeshColors.Surface)
            }
            RouteRow(stop.name, caption, look, connectorBelow = mine || index < stops.lastIndex)
        }
        if (mine) {
            val name = if (handedTo == 0) "No one nearby yet" else "${phones(handedTo)} nearby"
            val caption = if (handedTo == 0) {
                "This phone carries it and hands it on when someone comes in range."
            } else {
                "Each of them passes it on to the phones they meet."
            }
            RouteRow(name, caption, StopLook(MeshColors.PrimarySoft, MeshColors.Primary, MeshIcons.Radar), connectorBelow = false)
        }
    }
}

private data class StopLook(val background: Color, val foreground: Color, val icon: ImageVector? = null)

private val STOP_SIZE = 36.dp

/** A phone on the route: avatar on a vertical line, name and what it did. */
@Composable
private fun RouteRow(name: String, caption: String, look: StopLook, connectorBelow: Boolean) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.width(STOP_SIZE).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(name, size = STOP_SIZE, background = look.background, foreground = look.foreground, icon = look.icon)
            if (connectorBelow) {
                Box(Modifier.width(2.dp).weight(1f).heightIn(min = 14.dp).background(MeshColors.BorderStrong))
            }
        }
        Column(
            Modifier.weight(1f).padding(top = 1.dp, bottom = if (connectorBelow) 14.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(name, style = MeshTheme.type.label15)
            Text(caption, style = MeshTheme.type.caption12.copy(color = MeshColors.Muted))
        }
    }
}
