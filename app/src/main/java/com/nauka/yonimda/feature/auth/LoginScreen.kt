package com.nauka.yonimda.feature.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.BuildConfig
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.ui.components.PrimaryButton
import com.nauka.yonimda.ui.components.TopBarStyle
import com.nauka.yonimda.ui.components.YonimdaTopBar
import com.nauka.yonimda.ui.theme.BarlowSemiCondensed
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme

/**
 * Phone sign-in: phone number → 5-digit SMS code → (new users) optional name.
 * No design mockup exists; styled after the form screens (white top bar, grey background,
 * white bordered cards, 52dp primary button).
 */
@Composable
fun LoginScreen(onBack: () -> Unit, onLoggedIn: () -> Unit) {
    val container = LocalAppContainer.current
    val vm: LoginViewModel = viewModel { LoginViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.done) { if (state.done) onLoggedIn() }

    val handleBack = {
        when (state.step) {
            LoginStep.Phone -> onBack()
            LoginStep.Code -> vm.changePhone()
            LoginStep.Name -> vm.skipName()
        }
    }
    BackHandler(enabled = state.step != LoginStep.Phone) { handleBack() }

    val snackbar = remember { SnackbarHostState() }
    val resentText = stringResource(R.string.auth_code_sent)
    LaunchedEffect(state.codeResent) {
        if (state.codeResent) {
            vm.consumeCodeResent()
            snackbar.showSnackbar(resentText)
        }
    }

    LoginContent(
        state = state,
        showDevCode = state.devCode != null,
        onBack = handleBack,
        onPhoneChange = vm::onPhoneChange,
        onRequestCode = vm::requestCode,
        onCodeChange = vm::onCodeChange,
        onVerify = vm::verify,
        onResend = vm::resend,
        onFillDevCode = vm::fillDevCode,
        onChangePhone = vm::changePhone,
        onNameChange = vm::onNameChange,
        onSaveName = vm::saveName,
        onSkipName = vm::skipName,
        snackbar = snackbar,
    )
}

@Composable
private fun LoginContent(
    state: LoginUiState,
    showDevCode: Boolean,
    onBack: () -> Unit,
    onPhoneChange: (String) -> Unit,
    onRequestCode: () -> Unit,
    onCodeChange: (String) -> Unit,
    onVerify: () -> Unit,
    onResend: () -> Unit,
    onFillDevCode: () -> Unit,
    onChangePhone: () -> Unit,
    onNameChange: (String) -> Unit,
    onSaveName: () -> Unit,
    onSkipName: () -> Unit,
    snackbar: SnackbarHostState,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(YonimdaColors.Surface2),
    ) {
        Column(Modifier.fillMaxSize()) {
            YonimdaTopBar(
                title = stringResource(R.string.auth_title),
                style = TopBarStyle.White,
                onBack = onBack,
            )
            AnimatedContent(
                targetState = state.step,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "login-step",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { step ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                ) {
                    when (step) {
                        LoginStep.Phone -> PhoneStep(state, onPhoneChange, onRequestCode)
                        LoginStep.Code -> CodeStep(
                            state, showDevCode, onCodeChange, onVerify, onResend, onFillDevCode, onChangePhone,
                        )
                        LoginStep.Name -> NameStep(state, onNameChange, onSaveName, onSkipName)
                    }
                }
            }
        }
        SnackbarHost(
            snackbar,
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .imePadding(),
        )
    }
}

// ---------------------------------------------------------------- steps

@Composable
private fun PhoneStep(state: LoginUiState, onPhoneChange: (String) -> Unit, onRequestCode: () -> Unit) {
    StepHeader(stringResource(R.string.auth_phone_title), stringResource(R.string.auth_phone_subtitle))
    Spacer(Modifier.height(20.dp))

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    var focused by remember { mutableStateOf(false) }
    val label = stringResource(R.string.auth_phone_label)

    FieldLabel(label)
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(YonimdaShape.Medium)
            .background(YonimdaColors.Surface)
            .border(
                if (focused || state.error != null) 2.dp else 1.dp,
                when {
                    state.error != null -> YonimdaColors.Closed
                    focused -> YonimdaColors.Primary
                    else -> YonimdaColors.Border
                },
                YonimdaShape.Medium,
            )
            .clickable(role = Role.Button, onClickLabel = label) { runCatching { focus.requestFocus() } }
            .padding(start = 14.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.auth_phone_prefix),
            style = YonimdaText.Input.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
            color = YonimdaColors.Ink,
        )
        Box(
            Modifier
                .padding(horizontal = 12.dp)
                .width(1.dp)
                .height(24.dp)
                .background(YonimdaColors.Border),
        )
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (state.phoneDigits.isEmpty()) {
                Text(
                    stringResource(R.string.auth_phone_placeholder),
                    style = YonimdaText.Input.copy(fontSize = 18.sp),
                    color = YonimdaColors.Text3,
                    maxLines = 1,
                )
            }
            BasicTextField(
                value = state.phoneDigits,
                onValueChange = onPhoneChange,
                singleLine = true,
                enabled = !state.loading,
                textStyle = YonimdaText.Input.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = YonimdaColors.Ink),
                cursorBrush = SolidColor(YonimdaColors.Primary),
                visualTransformation = UzPhoneVisualTransformation,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onRequestCode() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .onFocusChanged { focused = it.isFocused }
                    .semantics {
                        contentDescription = label
                        contentType = ContentType.PhoneNumberNational
                    },
            )
        }
    }
    ErrorLine(state.error)
    Spacer(Modifier.height(20.dp))
    PrimaryButton(
        text = stringResource(R.string.auth_send_code),
        onClick = onRequestCode,
        enabled = state.phoneComplete,
        loading = state.loading,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    )
}

@Composable
private fun CodeStep(
    state: LoginUiState,
    showDevCode: Boolean,
    onCodeChange: (String) -> Unit,
    onVerify: () -> Unit,
    onResend: () -> Unit,
    onFillDevCode: () -> Unit,
    onChangePhone: () -> Unit,
) {
    StepHeader(
        stringResource(R.string.auth_code_title),
        stringResource(R.string.auth_code_subtitle, formatUzPhone(state.fullPhone)),
    )
    TextLink(stringResource(R.string.auth_change_phone), onClick = onChangePhone)
    Spacer(Modifier.height(12.dp))

    CodeInput(
        code = state.code,
        enabled = !state.loading,
        isError = state.error != null,
        onCodeChange = onCodeChange,
        onDone = onVerify,
    )
    ErrorLine(state.error)

    val dev = state.devCode
    if (showDevCode && dev != null) {
        Spacer(Modifier.height(12.dp))
        DevCodeChip(dev, onFillDevCode)
    }

    Spacer(Modifier.height(20.dp))
    PrimaryButton(
        text = stringResource(R.string.auth_verify),
        onClick = onVerify,
        enabled = state.codeComplete,
        loading = state.loading,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    )
    Spacer(Modifier.height(8.dp))
    val waiting = state.resendSeconds > 0
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier
                .heightIn(min = 48.dp)
                .clip(YonimdaShape.Small)
                .clickable(enabled = !waiting && !state.loading, role = Role.Button, onClick = onResend)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!waiting) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = YonimdaColors.Primary, modifier = Modifier.size(18.dp))
            }
            Text(
                if (waiting) stringResource(R.string.auth_resend_in, formatSeconds(state.resendSeconds))
                else stringResource(R.string.auth_resend),
                style = YonimdaText.Label,
                color = if (waiting) YonimdaColors.Text3 else YonimdaColors.Primary,
            )
        }
    }
}

@Composable
private fun NameStep(
    state: LoginUiState,
    onNameChange: (String) -> Unit,
    onSaveName: () -> Unit,
    onSkipName: () -> Unit,
) {
    StepHeader(stringResource(R.string.auth_name_title), stringResource(R.string.auth_name_subtitle))
    Spacer(Modifier.height(20.dp))
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    var focused by remember { mutableStateOf(false) }
    val label = stringResource(R.string.auth_name_label)
    FieldLabel(label)
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(YonimdaShape.Medium)
            .background(YonimdaColors.Surface)
            .border(
                if (focused) 2.dp else 1.dp,
                if (focused) YonimdaColors.Primary else YonimdaColors.Border,
                YonimdaShape.Medium,
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (state.name.isEmpty()) {
            Text(stringResource(R.string.auth_name_placeholder), style = YonimdaText.Input, color = YonimdaColors.Text3)
        }
        BasicTextField(
            value = state.name,
            onValueChange = onNameChange,
            singleLine = true,
            enabled = !state.loading,
            textStyle = YonimdaText.Input.copy(fontWeight = FontWeight.SemiBold, color = YonimdaColors.Ink),
            cursorBrush = SolidColor(YonimdaColors.Primary),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSaveName() }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .semantics {
                    contentDescription = label
                    contentType = ContentType.PersonFullName
                },
        )
    }
    ErrorLine(state.error)
    Spacer(Modifier.height(20.dp))
    PrimaryButton(
        text = stringResource(R.string.auth_name_save),
        onClick = onSaveName,
        enabled = state.name.isNotBlank(),
        loading = state.loading,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
    )
    Spacer(Modifier.height(8.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        TextLink(stringResource(R.string.auth_name_skip), onClick = onSkipName, enabled = !state.loading)
    }
}

// ---------------------------------------------------------------- pieces

@Composable
private fun StepHeader(title: String, subtitle: String) {
    Text(
        title,
        style = YonimdaText.ScreenTitle,
        color = YonimdaColors.Ink,
        modifier = Modifier.semantics { heading() },
    )
    Spacer(Modifier.height(6.dp))
    Text(subtitle, style = YonimdaText.Body, color = YonimdaColors.Text2)
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text,
        style = YonimdaText.Caption.copy(fontWeight = FontWeight.SemiBold),
        color = YonimdaColors.Text2,
        modifier = Modifier.padding(bottom = 6.dp),
    )
}

@Composable
private fun TextLink(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clip(YonimdaShape.Small)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, style = YonimdaText.Label, color = if (enabled) YonimdaColors.Primary else YonimdaColors.Text3)
    }
}

@Composable
private fun ErrorLine(code: String?) {
    if (code == null) return
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            Icons.Outlined.ErrorOutline,
            contentDescription = null,
            tint = YonimdaColors.Closed,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(16.dp),
        )
        Text(stringResource(authErrorRes(code)), style = YonimdaText.Secondary, color = YonimdaColors.Closed)
    }
}

/** Five boxes over an invisible text field (paste / SMS autofill keep working). */
@Composable
private fun CodeInput(
    code: String,
    enabled: Boolean,
    isError: Boolean,
    onCodeChange: (String) -> Unit,
    onDone: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    var focused by remember { mutableStateOf(false) }
    val label = stringResource(R.string.auth_code_label)
    BasicTextField(
        value = code,
        onValueChange = onCodeChange,
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { keyboard?.hide(); onDone() }),
        cursorBrush = SolidColor(Color.Transparent),
        textStyle = YonimdaText.Input.copy(color = Color.Transparent),
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .semantics {
                contentDescription = label
                contentType = ContentType.SmsOtpCode
            },
        decorationBox = { _ ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(CODE_LENGTH) { i ->
                    val char = code.getOrNull(i)?.toString() ?: ""
                    val active = focused && (i == code.length || (i == CODE_LENGTH - 1 && code.length == CODE_LENGTH))
                    Box(
                        Modifier
                            .weight(1f)
                            .height(60.dp)
                            .clip(YonimdaShape.Medium)
                            .background(YonimdaColors.Surface)
                            .border(
                                if (active || isError) 2.dp else 1.dp,
                                when {
                                    isError -> YonimdaColors.Closed
                                    active -> YonimdaColors.Primary
                                    char.isNotEmpty() -> YonimdaColors.Ink.copy(alpha = 0.35f)
                                    else -> YonimdaColors.Border
                                },
                                YonimdaShape.Medium,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            char,
                            style = YonimdaText.Price.copy(fontFamily = BarlowSemiCondensed, fontSize = 26.sp, lineHeight = 30.sp),
                            color = YonimdaColors.Ink,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        },
    )
}

/** Debug-only hint with the code returned by the dev server; tap to fill it in. */
@Composable
private fun DevCodeChip(code: String, onClick: () -> Unit) {
    val cd = stringResource(R.string.auth_dev_code_cd, code)
    Row(
        Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(YonimdaColors.PrimarySoft)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = cd }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Outlined.Sms, contentDescription = null, tint = YonimdaColors.Primary, modifier = Modifier.size(16.dp))
        Text(stringResource(R.string.auth_dev_code, code), style = YonimdaText.Badge.copy(fontSize = 14.sp), color = YonimdaColors.Primary)
    }
}

private fun formatSeconds(s: Int): String = "%d:%02d".format(s / 60, s % 60)

/** API / client error code → friendly localized message. */
fun authErrorRes(code: String): Int = when (code) {
    "invalid_phone", "validation_error" -> R.string.auth_error_invalid_phone
    "invalid_code" -> R.string.auth_error_invalid_code
    "code_expired" -> R.string.auth_error_code_expired
    "too_many_attempts" -> R.string.auth_error_too_many_attempts
    "too_many_requests" -> R.string.auth_error_too_many_requests
    "daily_limit" -> R.string.auth_error_daily_limit
    "sms_failed" -> R.string.auth_error_sms_failed
    "network" -> R.string.auth_error_network
    "user_blocked" -> R.string.auth_error_user_blocked
    else -> R.string.auth_error_generic
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun LoginCodePreview() {
    YonimdaTheme {
        LoginContent(
            state = LoginUiState(step = LoginStep.Code, phoneDigits = "901234567", code = "247", resendSeconds = 42, devCode = "24781"),
            showDevCode = true,
            onBack = {}, onPhoneChange = {}, onRequestCode = {}, onCodeChange = {}, onVerify = {}, onResend = {},
            onFillDevCode = {}, onChangePhone = {}, onNameChange = {}, onSaveName = {}, onSkipName = {},
            snackbar = remember { SnackbarHostState() },
        )
    }
}
