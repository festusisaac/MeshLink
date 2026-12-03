package app.meshlink.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.meshlink.platform.SetupStatus
import app.meshlink.ui.components.ButtonKind
import app.meshlink.ui.components.IconTapTarget
import app.meshlink.ui.components.InfoNote
import app.meshlink.ui.components.MeshButton
import app.meshlink.ui.components.MeshIcons
import app.meshlink.ui.components.meshCard
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme

/** Actions the permissions screen and radio warnings can trigger. */
class PermissionActions(
    val allowNearby: () -> Unit,
    val turnOnBluetooth: () -> Unit,
    val turnOnLocation: () -> Unit,
    val allowNotifications: () -> Unit,
)

/**
 * Step 2: grants what Nearby needs and switches the radios on, then starts relaying.
 *
 * @param onBack goes back to the name step, or `null` when there is nothing to go back to.
 */
@Composable
fun PermissionsScreen(
    status: SetupStatus,
    actions: PermissionActions,
    onBack: (() -> Unit)?,
    onStart: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxSize()
                .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 32.dp),
        ) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                PermissionsIntro(onBack)
                PermissionList(status, actions)
                InfoNote(
                    "Android may call this “Location”. MeshLink never tracks or shares where you are.",
                    modifier = Modifier.padding(top = 16.dp),
                )
            }

            Spacer(Modifier.height(24.dp))
            if (!status.nearbyAllowed) {
                Text(
                    "Allow nearby devices to start relaying.",
                    style = MeshTheme.type.body13.copy(color = MeshColors.Muted),
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 10.dp),
                )
            }
            MeshButton(
                text = "Start relaying",
                onClick = onStart,
                enabled = status.nearbyAllowed,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PermissionsIntro(onBack: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconTapTarget(MeshIcons.Back, "Back", onBack, Modifier.offset(x = (-10).dp))
        } else {
            Spacer(Modifier.size(44.dp))
        }
        Text("Step 2 of 2", style = MeshTheme.type.body13.copy(color = MeshColors.Muted))
    }
    Text(
        "Let MeshLink find people nearby",
        style = MeshTheme.type.display30,
        modifier = Modifier.padding(top = 16.dp),
    )
    Text(
        "Your phone talks directly to other phones over Bluetooth and Wi-Fi. No SIM, data or internet is used.",
        style = MeshTheme.type.body15.copy(color = MeshColors.InkSoft),
        modifier = Modifier.padding(top = 12.dp),
    )
}

@Composable
private fun PermissionList(status: SetupStatus, actions: PermissionActions) {
    Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PermissionRow(
            icon = MeshIcons.Radar,
            title = "Nearby devices",
            detail = "Find and connect to other MeshLink phones.",
            done = status.nearbyAllowed,
            doneLabel = "Allowed",
            actionLabel = "Allow",
            filled = true,
            onAction = actions.allowNearby,
        )
        PermissionRow(
            icon = MeshIcons.Bluetooth,
            title = "Bluetooth",
            detail = "Needed to reach phones close to you.",
            done = status.bluetoothOn,
            doneLabel = "On",
            actionLabel = "Turn on",
            filled = true,
            onAction = actions.turnOnBluetooth,
        )
        if (!status.locationOn) {
            PermissionRow(
                icon = MeshIcons.Location,
                title = "Location",
                detail = "Android needs it switched on to scan for phones.",
                done = false,
                doneLabel = "On",
                actionLabel = "Turn on",
                filled = true,
                onAction = actions.turnOnLocation,
            )
        }
        PermissionRow(
            icon = MeshIcons.Bell,
            title = "Notifications",
            detail = "Hear about new alerts while relaying.",
            done = status.notificationsAllowed,
            doneLabel = "Allowed",
            actionLabel = "Allow",
            filled = false,
            onAction = actions.allowNotifications,
        )
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    detail: String,
    done: Boolean,
    doneLabel: String,
    actionLabel: String,
    filled: Boolean,
    onAction: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().meshCard().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MeshColors.PrimarySoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = MeshColors.Primary, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MeshTheme.type.label15)
            Text(detail, style = MeshTheme.type.body13.copy(color = MeshColors.Muted))
        }
        if (done) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(MeshIcons.Check, null, tint = MeshColors.Primary, modifier = Modifier.size(16.dp))
                Text(doneLabel, style = MeshTheme.type.label13.copy(color = MeshColors.Primary))
            }
        } else {
            MeshButton(
                text = actionLabel,
                onClick = onAction,
                kind = if (filled) ButtonKind.Filled else ButtonKind.Outlined,
                height = 40.dp,
                radius = 10.dp,
                textStyle = MeshTheme.type.label13,
                contentPadding = PaddingValues(horizontal = 14.dp),
            )
        }
    }
}
