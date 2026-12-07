package app.meshlink.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.meshlink.engine.OutgoingFile
import app.meshlink.model.AlertCategory
import app.meshlink.ui.components.ButtonKind
import app.meshlink.ui.components.IconTapTarget
import app.meshlink.ui.components.MeshButton
import app.meshlink.ui.components.MeshIcons
import app.meshlink.ui.components.MeshTextField
import app.meshlink.ui.components.PendingAttachment
import app.meshlink.ui.components.meshCard
import app.meshlink.ui.phones
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme
import app.meshlink.ui.theme.colors
import app.meshlink.ui.theme.label

/** Order of the category picker, as in the design. */
private val PickerOrder = listOf(
    AlertCategory.HEALTH,
    AlertCategory.EMERGENCY,
    AlertCategory.MARKET,
    AlertCategory.GENERAL,
)

/**
 * New alert: pick a category, write the message, send it to everyone in the mesh.
 *
 * @param canSend `false` while relaying is off.
 * @param error why the last send or file pick failed, if it did.
 * @param attachment the file chosen to go with the alert, if any.
 */
@Composable
fun ComposeAlertScreen(
    nearby: Int,
    hopLimit: Int,
    maxLength: Int,
    canSend: Boolean,
    error: String?,
    attachment: OutgoingFile?,
    onAttach: () -> Unit,
    onRemoveAttachment: () -> Unit,
    onClose: () -> Unit,
    onSend: (AlertCategory, String) -> Unit,
) {
    var categoryName by rememberSaveable { mutableStateOf(AlertCategory.GENERAL.name) }
    val body = rememberTextFieldState()
    val category = AlertCategory.valueOf(categoryName)

    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 32.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconTapTarget(MeshIcons.Close, "Close", onClose, Modifier.offset(x = (-10).dp))
                Text("New alert", style = MeshTheme.type.title18)
                Spacer(Modifier.size(44.dp))
            }

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Text(
                    "What kind of alert?",
                    style = MeshTheme.type.label14,
                    modifier = Modifier.padding(top = 20.dp, bottom = 10.dp),
                )
                PickerOrder.chunked(2).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        row.forEach { option ->
                            CategoryOption(
                                category = option,
                                selected = option == category,
                                onClick = { categoryName = option.name },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                Text("Message", style = MeshTheme.type.label14, modifier = Modifier.padding(top = 14.dp, bottom = 10.dp))
                MeshTextField(
                    state = body,
                    maxLength = maxLength,
                    singleLine = false,
                    minHeight = 180.dp,
                    radius = 14.dp,
                    placeholder = "What should people nearby know?",
                    textStyle = MeshTheme.type.body16,
                    accessibleLabel = "Message",
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        error ?: "Keep it short and clear.",
                        style = MeshTheme.type.body13.copy(color = if (error != null) MeshColors.Danger else MeshColors.Muted),
                    )
                    Text("${body.text.length} / $maxLength", style = MeshTheme.type.body13.copy(color = MeshColors.Muted))
                }

                if (attachment != null) {
                    PendingAttachment(attachment, onRemoveAttachment, Modifier.padding(top = 14.dp))
                } else {
                    MeshButton(
                        text = "Attach a photo or file",
                        icon = MeshIcons.Paperclip,
                        onClick = onAttach,
                        kind = ButtonKind.Outlined,
                        height = 44.dp,
                        radius = 12.dp,
                        textStyle = MeshTheme.type.label14,
                        modifier = Modifier.padding(top = 14.dp).fillMaxWidth(),
                    )
                }

                Row(
                    Modifier.padding(top = 20.dp).fillMaxWidth().meshCard(radius = 14.dp).padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(MeshIcons.Network, null, tint = MeshColors.Primary, modifier = Modifier.size(22.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Goes to everyone in the mesh", style = MeshTheme.type.label14)
                        Text(
                            when {
                                !canSend -> "Relaying is off. Turn it on in Network to send alerts."
                                nearby == 0 ->
                                    "No one is in range right now. Your phone carries it and passes it on, " +
                                        "for up to $hopLimit hops, as soon as someone comes close."
                                else ->
                                    "Sent now to ${phones(nearby)} nearby, then passed on for up to $hopLimit hops. " +
                                        "Phones out of range get it when they come close."
                            },
                            style = MeshTheme.type.body13.copy(color = MeshColors.Muted),
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            MeshButton(
                text = "Send alert",
                icon = MeshIcons.Send,
                onClick = { onSend(category, body.text.toString()) },
                enabled = canSend && (body.text.isNotBlank() || attachment != null),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CategoryOption(
    category: AlertCategory,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = category.colors()
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(if (selected) colors.background else MeshColors.Surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.foreground else MeshColors.BorderStrong, shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(MeshIcons.forCategory(category), null, tint = colors.foreground, modifier = Modifier.size(20.dp))
        Text(
            category.label,
            style = MeshTheme.type.label15.copy(color = colors.foreground, fontWeight = FontWeight.SemiBold),
        )
    }
}
