package app.meshlink.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.meshlink.ui.components.MeshButton
import app.meshlink.ui.components.MeshSymbol
import app.meshlink.ui.components.MeshTextField
import app.meshlink.ui.components.MeshWordmark
import app.meshlink.ui.components.meshCard
import app.meshlink.ui.theme.MeshColors
import app.meshlink.ui.theme.MeshTheme

/**
 * Welcome: explains MeshLink and asks for a display name.
 *
 * @param stepText e.g. "Step 1 of 2", or `null` when there is no second step.
 * @param error message from a failed save, shown under the field.
 */
@Composable
fun OnboardingScreen(
    initialName: String,
    stepText: String?,
    error: String?,
    onContinue: (String) -> Unit,
) {
    val name = rememberTextFieldState(initialName)
    val canContinue = name.text.isNotBlank()
    val submit = { if (canContinue) onContinue(name.text.toString()) }

    Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxSize()
                .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 32.dp),
        ) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MeshWordmark()
                    stepText?.let { Text(it, style = MeshTheme.type.body13.copy(color = MeshColors.Muted)) }
                }

                Box(
                    Modifier.padding(top = 28.dp).fillMaxWidth().height(230.dp).meshCard(radius = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    MeshSymbol(size = 190.dp, heavy = false)
                }

                Text(
                    "Messages that travel without internet",
                    style = MeshTheme.type.display32,
                    modifier = Modifier.padding(top = 24.dp),
                )
                Text(
                    "Alerts hop from phone to phone, person to person, until they reach everyone nearby.",
                    style = MeshTheme.type.body16.copy(color = MeshColors.InkSoft),
                    modifier = Modifier.padding(top = 12.dp),
                )

                Column(Modifier.padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("What should people call you?", style = MeshTheme.type.label14)
                    MeshTextField(
                        state = name,
                        maxLength = MAX_NAME,
                        placeholder = "Your name",
                        modifier = Modifier.fillMaxWidth(),
                        accessibleLabel = "What should people call you?",
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done,
                        ),
                        onSubmit = submit,
                    )
                    Text(
                        error ?: "Shown on the alerts and messages you send.",
                        style = MeshTheme.type.body13.copy(
                            color = if (error != null) MeshColors.Danger else MeshColors.Muted,
                        ),
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            MeshButton(
                text = "Continue",
                onClick = submit,
                enabled = canContinue,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private const val MAX_NAME = 30
