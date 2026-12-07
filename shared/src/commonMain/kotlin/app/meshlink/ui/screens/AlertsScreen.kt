package app.meshlink.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.meshlink.model.AlertCategory
import app.meshlink.model.MeshMessage
import app.meshlink.model.MessageType
import app.meshlink.platform.SetupStatus
import app.meshlink.ui.components.AttachmentActions
import app.meshlink.ui.components.AttachmentView
import app.meshlink.ui.components.CategoryBadge
import app.meshlink.ui.components.MeshButton
import app.meshlink.ui.components.MeshIcons
import app.meshlink.ui.components.MeshWordmark
import app.meshlink.ui.components.StatusPill
import app.meshlink.ui.components.meshCard
import app.meshlink.ui.relativeTime
import app.meshlink.ui.rememberNow
import app.meshlink.ui.routeText
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme
import app.meshlink.ui.theme.label

/**
 * The community alerts feed with category filters and the New alert button. Tapping an alert
 * opens its route.
 *
 * @param showBrand shows the logo row (phones); the desktop sidebar already has it.
 */
@Composable
fun AlertsScreen(
    messages: List<MeshMessage>,
    myNodeId: String,
    status: MeshStatus,
    showBrand: Boolean,
    onOpenNetwork: () -> Unit,
    onNewAlert: () -> Unit,
    onOpenAlert: (MeshMessage) -> Unit,
    attachments: AttachmentActions = AttachmentActions.None,
) {
    var filterName by rememberSaveable { mutableStateOf<String?>(null) }
    val filter = filterName?.let { name -> AlertCategory.entries.firstOrNull { it.name == name } }
    val alerts = messages.filter { it.type == MessageType.ALERT && (filter == null || it.category == filter) }
    val now = rememberNow()

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = CONTENT_MAX_WIDTH).fillMaxSize(),
            contentPadding = PaddingValues(bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column(
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (showBrand) Arrangement.SpaceBetween else Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showBrand) MeshWordmark()
                        MeshStatusPill(status, onOpenNetwork)
                    }
                    Text("Community alerts", style = MeshTheme.type.display28, modifier = Modifier.padding(top = 4.dp))
                    Text(
                        "Passed phone to phone. No internet needed.",
                        style = MeshTheme.type.body14.copy(color = MeshColors.Muted),
                    )
                }
            }
            item {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip("All", selected = filter == null) { filterName = null }
                    AlertCategory.entries.forEach { category ->
                        FilterChip(category.label, selected = filter == category) { filterName = category.name }
                    }
                }
            }
            if (alerts.isEmpty()) {
                item { EmptyAlerts(filtered = filter != null) }
            }
            items(alerts, key = { it.id }) { message ->
                AlertCard(message, myNodeId, now, attachments, onClick = { onOpenAlert(message) }, Modifier.padding(horizontal = 16.dp))
            }
        }

        MeshButton(
            text = "New alert",
            onClick = onNewAlert,
            icon = MeshIcons.Plus,
            height = 52.dp,
            radius = 999.dp,
            textStyle = MeshTheme.type.label15,
            contentPadding = PaddingValues(horizontal = 20.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .shadow(12.dp, RoundedCornerShape(999.dp), ambientColor = MeshColors.Ink, spotColor = MeshColors.Ink),
        )
    }
}

/** Widest the phone-style feeds grow on desktop and tablets. */
internal val CONTENT_MAX_WIDTH = 760.dp

/** Connection summary shown in the alerts header. */
data class MeshStatus(
    val relaying: Boolean,
    val nearby: Int,
    val setup: SetupStatus,
)

/** "3 nearby · relaying", or what is stopping the phone from relaying. Opens Network. */
@Composable
fun MeshStatusPill(status: MeshStatus, onClick: () -> Unit) {
    val problem = when {
        !status.relaying -> "Not relaying"
        !status.setup.nearbyAllowed -> "Nearby not allowed"
        !status.setup.bluetoothOn -> "Bluetooth off"
        !status.setup.locationOn -> "Location off"
        else -> null
    }
    when {
        problem == null -> StatusPill("${status.nearby} nearby · relaying", onClick = onClick)
        !status.relaying -> StatusPill(
            problem,
            foreground = MeshColors.InkSoft,
            background = MeshColors.Sand,
            onClick = onClick,
        )
        else -> StatusPill(
            problem,
            foreground = MeshColors.Danger,
            background = MeshColors.DangerSoft,
            onClick = onClick,
        )
    }
}

@Composable
private fun FilterChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .background(if (selected) MeshColors.Ink else MeshColors.Surface)
            .then(if (selected) Modifier else Modifier.border(1.dp, MeshColors.BorderStrong, shape))
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = if (selected) 16.dp else 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MeshTheme.type.label13.copy(
                color = if (selected) MeshColors.Surface else MeshColors.Ink,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
        )
    }
}

@Composable
private fun AlertCard(
    message: MeshMessage,
    myNodeId: String,
    now: Long,
    attachments: AttachmentActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mine = message.senderId == myNodeId
    Column(
        modifier = modifier
            .fillMaxWidth()
            .meshCard()
            .clickable(role = Role.Button, onClickLabel = "Show how it reached you", onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            message.category?.let { CategoryBadge(it) }
            Text(relativeTime(message.createdAt, now), style = MeshTheme.type.caption12.copy(color = MeshColors.Muted))
        }
        if (message.attachment?.name != message.body) Text(message.body, style = MeshTheme.type.body15)
        message.attachment?.let { AttachmentView(it, attachments) }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                buildAnnotatedString {
                    append("From ")
                    withStyle(SpanStyle(color = MeshColors.Ink, fontWeight = FontWeight.SemiBold)) {
                        append(if (mine) "you" else message.senderName)
                    }
                },
                style = MeshTheme.type.caption12.copy(color = MeshColors.Muted),
            )
            Text(
                if (mine) "sent from this phone" else message.routeText(),
                style = MeshTheme.type.caption12.copy(color = MeshColors.Muted),
            )
        }
    }
}

@Composable
private fun EmptyAlerts(filtered: Boolean) {
    Column(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().meshCard().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(if (filtered) "No alerts in this category" else "No alerts yet", style = MeshTheme.type.label15)
        Text(
            "Alerts from people nearby show up here, even ones that hopped through several phones. " +
                "Tap New alert to send one.",
            style = MeshTheme.type.body14.copy(color = MeshColors.Muted),
        )
    }
}
