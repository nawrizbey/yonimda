package com.nauka.yonimda.feature.help

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.BuildConfig
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.ui.components.PrimaryButton
import com.nauka.yonimda.ui.components.SecondaryButton
import com.nauka.yonimda.ui.components.SectionLabel
import com.nauka.yonimda.ui.components.TopBarStyle
import com.nauka.yonimda.ui.components.YonimdaTopBar
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme

/** "Yordam va aloqa": feedback form (POST /feedback) + "Ilova haqida" block. */
@Composable
fun HelpScreen(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val vm: HelpViewModel = viewModel { HelpViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    HelpContent(
        state = state,
        onBack = onBack,
        onMessageChange = vm::onMessageChange,
        onContactChange = vm::onContactChange,
        onSend = vm::send,
        onWriteAnother = vm::writeAnother,
    )
}

@Composable
private fun HelpContent(
    state: HelpUiState,
    onBack: () -> Unit,
    onMessageChange: (String) -> Unit,
    onContactChange: (String) -> Unit,
    onSend: () -> Unit,
    onWriteAnother: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(YonimdaColors.Surface2),
    ) {
        YonimdaTopBar(
            title = stringResource(R.string.help_title),
            style = TopBarStyle.White,
            onBack = onBack,
        )
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        ) {
            SectionLabel(stringResource(R.string.help_section_feedback))
            Card {
                if (state.sent) SentContent(onWriteAnother) else FormContent(state, onMessageChange, onContactChange, onSend)
            }

            SectionLabel(stringResource(R.string.help_section_about))
            Card {
                Text(stringResource(R.string.help_about_text), style = YonimdaText.Body, color = YonimdaColors.Ink)
                Text(
                    stringResource(R.string.help_version, BuildConfig.VERSION_NAME),
                    style = YonimdaText.Secondary,
                    color = YonimdaColors.Text2,
                )
            }
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
private fun FormContent(
    state: HelpUiState,
    onMessageChange: (String) -> Unit,
    onContactChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    Text(stringResource(R.string.help_intro), style = YonimdaText.Secondary, color = YonimdaColors.Text2)
    LabeledField(
        label = stringResource(R.string.help_message_label),
        value = state.message,
        onValueChange = onMessageChange,
        placeholder = stringResource(R.string.help_message_placeholder),
        enabled = !state.sending,
        singleLine = false,
        minHeight = 128.dp,
        imeAction = ImeAction.Default,
        capitalization = KeyboardCapitalization.Sentences,
    )
    LabeledField(
        label = stringResource(R.string.help_contact_label),
        value = state.contact,
        onValueChange = onContactChange,
        placeholder = stringResource(R.string.help_contact_placeholder),
        enabled = !state.sending,
        singleLine = true,
        minHeight = 44.dp,
        imeAction = ImeAction.Done,
        capitalization = KeyboardCapitalization.None,
    )
    state.error?.let { code ->
        Row(
            Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Assertive },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                Icons.Outlined.ErrorOutline, contentDescription = null, tint = YonimdaColors.Closed,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(16.dp),
            )
            Text(
                stringResource(if (code == "network") R.string.help_error_network else R.string.help_error_generic),
                style = YonimdaText.Secondary,
                color = YonimdaColors.Closed,
            )
        }
    }
    PrimaryButton(
        text = stringResource(R.string.help_send),
        onClick = onSend,
        icon = Icons.AutoMirrored.Rounded.Send,
        enabled = state.message.isNotBlank(),
        loading = state.sending,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    )
}

@Composable
private fun SentContent(onWriteAnother: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(56.dp)
                .background(YonimdaColors.Open, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
        Text(
            stringResource(R.string.help_sent_title),
            style = YonimdaText.SectionTitle,
            color = YonimdaColors.Ink,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.help_sent_text),
            style = YonimdaText.Body,
            color = YonimdaColors.Text2,
            textAlign = TextAlign.Center,
        )
    }
    SecondaryButton(
        text = stringResource(R.string.help_send_another),
        onClick = onWriteAnother,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    )
}

/** Form field in the Qoshish style: 13sp label, white box, 1dp border (2dp primary when focused). */
@Composable
private fun LabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    singleLine: Boolean,
    minHeight: Dp,
    imeAction: ImeAction,
    capitalization: KeyboardCapitalization,
) {
    var focused by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            label,
            style = YonimdaText.Caption.copy(fontWeight = FontWeight.SemiBold),
            color = YonimdaColors.Text2,
        )
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = maxOf(minHeight, 48.dp))
                .clip(YonimdaShape.Small)
                .background(YonimdaColors.Surface)
                .border(
                    if (focused) 2.dp else 1.dp,
                    if (focused) YonimdaColors.Primary else YonimdaColors.Border,
                    YonimdaShape.Small,
                )
                .padding(horizontal = 12.dp, vertical = 12.dp),
            contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
        ) {
            if (value.isEmpty()) {
                Text(placeholder, style = YonimdaText.Input, color = YonimdaColors.Text3)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = singleLine,
                textStyle = YonimdaText.Input.copy(fontWeight = FontWeight.SemiBold, color = YonimdaColors.Ink),
                cursorBrush = SolidColor(YonimdaColors.Primary),
                keyboardOptions = KeyboardOptions(capitalization = capitalization, imeAction = imeAction),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = label },
            )
        }
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun HelpPreview() {
    YonimdaTheme {
        HelpContent(HelpUiState(message = "Salom!"), {}, {}, {}, {}, {})
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun HelpSentPreview() {
    YonimdaTheme {
        HelpContent(HelpUiState(sent = true), {}, {}, {}, {}, {})
    }
}
