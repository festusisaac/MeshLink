package app.meshlink.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.meshlink.model.AlertCategory
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme
import app.meshlink.ui.theme.colors
import app.meshlink.ui.theme.label

/** White card with the design's hairline border. */
fun Modifier.meshCard(radius: Dp = 16.dp, background: Color = MeshColors.Surface): Modifier =
    this
        .clip(RoundedCornerShape(radius))
        .background(background)
        .border(1.dp, MeshColors.Border, RoundedCornerShape(radius))

/** How a [MeshButton] is filled. */
enum class ButtonKind { Filled, Outlined, Danger, Quiet, Night }

/**
 * A button in the MeshLink style. [height] follows the design: 56 for main actions, 40â€“46 for
 * inline ones.
 */
@Composable
fun MeshButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.Filled,
    enabled: Boolean = true,
    height: Dp = 56.dp,
    radius: Dp = 14.dp,
    icon: ImageVector? = null,
    textStyle: TextStyle = MeshTheme.type.label16,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
) {
    val (background, foreground, border) = when (kind) {
        ButtonKind.Filled -> Triple(MeshColors.Primary, MeshColors.Surface, null)
        ButtonKind.Outlined -> Triple(MeshColors.Surface, MeshColors.Primary, MeshColors.Primary)
        ButtonKind.Danger -> Triple(MeshColors.Surface, MeshColors.Danger, MeshColors.Danger)
        ButtonKind.Quiet -> Triple(MeshColors.Surface, MeshColors.Ink, MeshColors.BorderStrong)
        ButtonKind.Night -> Triple(MeshColors.NightTile, MeshColors.Surface, MeshColors.NightBorder)
    }
    val shape = RoundedCornerShape(radius)
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = height)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(background)
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = foreground, modifier = Modifier.size(18.dp)) }
        Text(text, style = textStyle.copy(color = foreground))
    }
}

/** 44 dp icon-only button (back, close). */
@Composable
fun IconTapTarget(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MeshColors.Ink,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** Rounded status pill with a coloured dot, e.g. "3 nearby Â· relaying". */
@Composable
fun StatusPill(
    text: String,
    modifier: Modifier = Modifier,
    foreground: Color = MeshColors.Primary,
    background: Color = MeshColors.PrimarySoft,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(foreground))
        Text(text, style = MeshTheme.type.label13.copy(color = foreground))
    }
}

/** Small label pill, e.g. "Nearby" or "Wi-Fi hub". */
@Composable
fun Tag(text: String, foreground: Color, background: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MeshTheme.type.captionStrong12.copy(color = foreground),
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** Category badge with its icon, as on alert cards. */
@Composable
fun CategoryBadge(category: AlertCategory, modifier: Modifier = Modifier) {
    val colors = category.colors()
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(colors.background)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(MeshIcons.forCategory(category), null, tint = colors.foreground, modifier = Modifier.size(14.dp))
        Text(category.label, style = MeshTheme.type.captionStrong12.copy(color = colors.foreground))
    }
}

/** Round initial avatar. */
@Composable
fun Avatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    background: Color = MeshColors.PrimarySoft,
    foreground: Color = MeshColors.Primary,
    icon: ImageVector? = null,
) {
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(background),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = foreground, modifier = Modifier.size(size / 2))
        } else {
            Text(
                initialOf(name),
                style = MeshTheme.type.label16.copy(color = foreground, fontWeight = FontWeight.Bold),
            )
        }
    }
}

/** First letter of a name for avatars. */
fun initialOf(name: String): String = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

/** Sand-coloured note with an info icon, used for privacy and how-it-works hints. */
@Composable
fun InfoNote(text: String, modifier: Modifier = Modifier, showIcon: Boolean = true) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MeshColors.Sand)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showIcon) {
            Icon(MeshIcons.Info, null, tint = MeshColors.InkSoft, modifier = Modifier.size(18.dp).offset(y = 1.dp))
        }
        Text(text, style = MeshTheme.type.body13.copy(color = MeshColors.InkSoft))
    }
}

/**
 * Single- or multi-line text field drawn like the design: white fill, 1.5 dp blue border when
 * focused, a quiet border otherwise.
 *
 * @param maxLength characters accepted, or `null` for no limit.
 * @param onSubmit called for the keyboard's action key (Done, Send, Go).
 */
@Composable
fun MeshTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    maxLength: Int? = null,
    minHeight: Dp = 52.dp,
    radius: Dp = 12.dp,
    background: Color = MeshColors.Surface,
    textStyle: TextStyle = MeshTheme.type.body16.copy(fontWeight = FontWeight.Medium),
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onSubmit: (() -> Unit)? = null,
    accessibleLabel: String? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(radius)
    val borderColor = if (focused) MeshColors.Primary else MeshColors.BorderStrong
    val borderWidth = if (focused) 1.5.dp else 1.dp
    BasicTextField(
        state = state,
        modifier = modifier.then(
            if (accessibleLabel != null) Modifier.semantics { contentDescription = accessibleLabel } else Modifier,
        ),
        inputTransformation = maxLength?.let { InputTransformation.maxLengthTrim(it) },
        textStyle = textStyle,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onSubmit?.let { submit -> KeyboardActionHandler { submit() } },
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(),
        interactionSource = interactionSource,
        cursorBrush = SolidColor(MeshColors.Primary),
        decorator = { inner ->
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = minHeight)
                    .clip(shape)
                    .background(background)
                    .border(borderWidth, borderColor, shape)
                    .padding(contentPadding),
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
            ) {
                if (state.text.isEmpty() && placeholder.isNotEmpty()) {
                    Text(placeholder, style = textStyle.copy(color = MeshColors.Muted, fontWeight = FontWeight.Normal))
                }
                inner()
            }
        },
    )
}

/** On/off switch drawn like the design's relaying toggle (52 Ã— 32). */
@Composable
fun MeshSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    onColor: Color = MeshColors.NightAccent,
    offColor: Color = MeshColors.NightBorder,
) {
    Box(
        modifier = modifier
            .size(width = 52.dp, height = 32.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (checked) onColor else offColor)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .semantics {
                contentDescription = label
                stateDescription = if (checked) "On" else "Off"
            }
            .padding(4.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(MeshColors.Surface))
    }
}

/** Big number with a caption under it. */
@Composable
fun StatTile(
    value: String,
    caption: String,
    modifier: Modifier = Modifier,
    background: Color = MeshColors.Ground,
    valueStyle: TextStyle = MeshTheme.type.stat24,
    captionColor: Color = MeshColors.Muted,
    captionFirst: Boolean = false,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        val captionText = @Composable { Text(caption, style = MeshTheme.type.caption12.copy(color = captionColor)) }
        if (captionFirst) captionText()
        Text(value, style = valueStyle)
        if (!captionFirst) captionText()
    }
}

/** Section heading above a card, e.g. "Nearby now". */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MeshTheme.type.label14, modifier = modifier.padding(horizontal = 4.dp))
}
