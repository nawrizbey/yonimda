package com.nauka.yonimda.feature.business

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.ApiErrors
import com.nauka.yonimda.ui.components.PrimaryButton
import com.nauka.yonimda.ui.components.TopBarStyle
import com.nauka.yonimda.ui.components.YonimdaTopBar
import com.nauka.yonimda.ui.components.apiErrorText
import com.nauka.yonimda.ui.components.categoryIcon
import com.nauka.yonimda.ui.theme.StatusBarIcons
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import java.util.Locale

@Composable
fun AddVenueScreen(onBack: () -> Unit, onLogin: () -> Unit) {
    val container = LocalAppContainer.current
    val vm: AddVenueViewModel = viewModel { AddVenueViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val loggedIn by container.session.isLoggedIn.collectAsStateWithLifecycle(initialValue = container.session.isLoggedInNow)

    StatusBarIcons(darkIcons = true)

    Column(
        Modifier
            .fillMaxSize()
            .background(YonimdaColors.Surface2)
    ) {
        YonimdaTopBar(
            title = stringResource(R.string.business_add_title),
            subtitle = stringResource(R.string.business_add_subtitle),
            onBack = onBack,
            style = TopBarStyle.White,
        )
        if (state.sent) {
            SentContent(onDone = onBack)
        } else {
            FormContent(state, vm, loggedIn, onLogin)
        }
    }
}

@Composable
private fun FormContent(state: AddVenueState, vm: AddVenueViewModel, loggedIn: Boolean, onLogin: () -> Unit) {
    val required = stringResource(R.string.business_required)
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.useCurrentLocation()
    }
    val container = LocalAppContainer.current

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Steps
        Column(
            Modifier
                .fillMaxWidth()
                .background(YonimdaColors.Surface, YonimdaShape.Large)
                .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StepRow(
                number = 1,
                status = if (loggedIn) StepStatus.Done else StepStatus.Current,
                title = stringResource(R.string.business_step1_title),
                text = stringResource(if (loggedIn) R.string.business_step1_text else R.string.business_step1_login),
                onClick = if (loggedIn) null else onLogin,
            )
            StepRow(
                number = 2,
                status = if (loggedIn) StepStatus.Current else StepStatus.Upcoming,
                title = stringResource(R.string.business_step2_title),
                text = stringResource(R.string.business_step2_text),
            )
            StepRow(
                number = 3,
                status = StepStatus.Upcoming,
                title = stringResource(R.string.business_step3_title),
                text = stringResource(R.string.business_step3_text),
            )
        }

        // Form
        Column(
            Modifier
                .fillMaxWidth()
                .background(YonimdaColors.Surface, YonimdaShape.Large)
                .border(2.dp, YonimdaColors.Primary, YonimdaShape.Large)
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FormField(
                label = stringResource(R.string.business_name),
                value = state.name,
                onValueChange = vm::setName,
                placeholder = stringResource(R.string.business_name_hint),
                error = if (state.showErrors && !state.nameValid) required else null,
                capitalization = KeyboardCapitalization.Sentences,
            )
            CategoryField(state, vm, error = if (state.showErrors && !state.categoryValid) required else null)
            FormField(
                label = stringResource(R.string.business_landmark),
                value = state.landmark,
                onValueChange = vm::setLandmark,
                placeholder = stringResource(R.string.business_landmark_hint),
                capitalization = KeyboardCapitalization.Sentences,
            )
            FormField(
                label = stringResource(R.string.business_address),
                value = state.address,
                onValueChange = vm::setAddress,
                placeholder = stringResource(R.string.business_address_hint),
                error = if (state.showErrors && !state.addressValid) required else null,
                capitalization = KeyboardCapitalization.Sentences,
            )
            LocationRow(
                state = state,
                onUse = {
                    if (container.location.hasPermission()) vm.useCurrentLocation()
                    else locationPermission.launch(
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                    )
                },
                onClear = vm::clearLocation,
            )
            FormField(
                label = stringResource(R.string.business_contact_name),
                value = state.contactName,
                onValueChange = vm::setContactName,
                placeholder = "",
                capitalization = KeyboardCapitalization.Words,
            )
            FormField(
                label = stringResource(R.string.business_phone),
                value = state.phone,
                onValueChange = vm::setPhone,
                placeholder = stringResource(R.string.business_phone_hint),
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Done,
            )
        }

        // Next step note
        Row(
            Modifier
                .fillMaxWidth()
                .background(YonimdaColors.PrimarySoft, YonimdaShape.Large)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .background(YonimdaColors.Primary, YonimdaShape.Small),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Text(
                stringResource(R.string.business_next_step_note),
                style = YonimdaText.Secondary,
                color = YonimdaColors.Ink,
                modifier = Modifier.weight(1f),
            )
        }

        state.error?.let { code ->
            Text(
                when (code) {
                    ApiErrors.AUTH_REQUIRED -> stringResource(R.string.business_login_first)
                    ApiErrors.NETWORK -> apiErrorText(code)
                    else -> stringResource(R.string.business_submit_error)
                },
                style = YonimdaText.Body,
                color = YonimdaColors.Closed,
            )
        }

        PrimaryButton(
            text = stringResource(R.string.business_submit),
            onClick = { if (!vm.submit()) onLogin() },
            loading = state.submitting,
            icon = Icons.AutoMirrored.Rounded.ArrowForward,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        )
        if (!loggedIn) {
            Text(
                stringResource(R.string.business_login_first),
                style = YonimdaText.Caption,
                color = YonimdaColors.Text2,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Text(
            stringResource(R.string.business_price_note),
            style = YonimdaText.Caption.copy(lineHeight = 17.sp),
            color = YonimdaColors.Text2,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

private enum class StepStatus { Done, Current, Upcoming }

@Composable
private fun StepRow(number: Int, status: StepStatus, title: String, text: String, onClick: (() -> Unit)? = null) {
    val doneCd = stringResource(R.string.business_step_done_cd)
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val circle = Modifier.size(32.dp)
        when (status) {
            StepStatus.Done -> Box(
                circle
                    .background(YonimdaColors.Open, CircleShape)
                    .semantics { contentDescription = doneCd },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            StepStatus.Current -> Box(circle.background(YonimdaColors.Primary, CircleShape), contentAlignment = Alignment.Center) {
                Text(number.toString(), style = YonimdaText.Button.copy(fontWeight = FontWeight.ExtraBold), color = Color.White)
            }
            StepStatus.Upcoming -> Box(
                circle
                    .background(YonimdaColors.Surface, CircleShape)
                    .border(2.dp, YonimdaColors.Border, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(number.toString(), style = YonimdaText.Button.copy(fontWeight = FontWeight.ExtraBold), color = YonimdaColors.Text2)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = YonimdaText.Button, color = YonimdaColors.Ink)
            Text(
                text,
                style = YonimdaText.Caption,
                color = if (onClick != null) YonimdaColors.Primary else YonimdaColors.Text2,
            )
        }
    }
}

@Composable
private fun CategoryField(state: AddVenueState, vm: AddVenueViewModel, error: String?) {
    var open by remember { mutableStateOf(false) }
    val selected = state.categories.firstOrNull { it.id == state.categoryId }
    val label = stringResource(R.string.business_category)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FieldLabel(label)
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(YonimdaColors.Surface, YonimdaShape.Small)
                    .border(
                        if (error != null) 2.dp else 1.dp,
                        if (error != null) YonimdaColors.Closed else YonimdaColors.Border,
                        YonimdaShape.Small,
                    )
                    .clickable(role = Role.DropdownList, onClickLabel = label) {
                        if (state.categories.isEmpty()) vm.loadCategories() else open = true
                    }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (selected != null) {
                    Icon(categoryIcon(selected.icon.ifBlank { selected.slug }), contentDescription = null, tint = YonimdaColors.Primary, modifier = Modifier.size(20.dp))
                }
                Text(
                    selected?.name ?: stringResource(R.string.business_category_pick),
                    style = if (selected != null) YonimdaText.Input.copy(fontWeight = FontWeight.SemiBold) else YonimdaText.Input,
                    color = if (selected != null) YonimdaColors.Ink else YonimdaColors.Text3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (state.categoriesLoading) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = YonimdaColors.Primary)
                } else {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = YonimdaColors.Text3)
                }
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                state.categories.forEach { c ->
                    DropdownMenuItem(
                        text = { Text(c.name, style = YonimdaText.RowTitle) },
                        leadingIcon = { Icon(categoryIcon(c.icon.ifBlank { c.slug }), contentDescription = null, tint = YonimdaColors.Primary) },
                        trailingIcon = if (c.id == state.categoryId) {
                            { Icon(Icons.Rounded.Check, contentDescription = null, tint = YonimdaColors.Primary) }
                        } else null,
                        onClick = {
                            open = false
                            vm.setCategory(c.id)
                        },
                    )
                }
            }
        }
        if (state.categoriesError != null && state.categories.isEmpty()) {
            Text(apiErrorText(state.categoriesError), style = YonimdaText.Caption, color = YonimdaColors.Closed)
        } else if (error != null) {
            Text(error, style = YonimdaText.Caption, color = YonimdaColors.Closed)
        }
    }
}

@Composable
private fun LocationRow(state: AddVenueState, onUse: () -> Unit, onClear: () -> Unit) {
    val loc = state.location
    val (icon, text, color) = when (state.locationStatus) {
        LocationStatus.Set -> Triple(
            Icons.Outlined.Place,
            stringResource(R.string.business_location_set, loc?.let { String.format(Locale.US, "%.5f, %.5f", it.lat, it.lng) } ?: ""),
            YonimdaColors.Open,
        )
        LocationStatus.Finding -> Triple(Icons.Outlined.MyLocation, stringResource(R.string.business_location_finding), YonimdaColors.Text2)
        LocationStatus.Failed -> Triple(Icons.Outlined.MyLocation, stringResource(R.string.business_location_failed), YonimdaColors.Closed)
        LocationStatus.None -> Triple(Icons.Outlined.MyLocation, stringResource(R.string.business_location_use), YonimdaColors.Primary)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, enabled = state.locationStatus != LocationStatus.Finding, onClick = onUse),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.locationStatus == LocationStatus.Finding) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = YonimdaColors.Primary)
        } else {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        }
        Text(
            text,
            style = YonimdaText.Secondary.copy(fontWeight = if (state.locationStatus == LocationStatus.None) FontWeight.SemiBold else FontWeight.Medium),
            color = if (state.locationStatus == LocationStatus.Set) YonimdaColors.Text2 else color,
            modifier = Modifier.weight(1f),
        )
        if (state.locationStatus == LocationStatus.Set) {
            IconButton(onClick = onClear) {
                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.business_location_clear), tint = YonimdaColors.Text3, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun SentContent(onDone: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(72.dp)
                .background(YonimdaColors.OpenSoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = YonimdaColors.Open, modifier = Modifier.size(40.dp))
        }
        Text(
            stringResource(R.string.business_sent_title),
            style = YonimdaText.SectionTitle.copy(fontSize = 22.sp, lineHeight = 28.sp),
            color = YonimdaColors.Ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(R.string.business_sent_text),
            style = YonimdaText.Body,
            color = YonimdaColors.Text2,
            textAlign = TextAlign.Center,
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .background(YonimdaColors.PrimarySoft, YonimdaShape.Large)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .background(YonimdaColors.Primary, YonimdaShape.Small),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Text(
                stringResource(R.string.business_next_step_note),
                style = YonimdaText.Secondary,
                color = YonimdaColors.Ink,
                modifier = Modifier.weight(1f),
            )
        }
        PrimaryButton(
            text = stringResource(R.string.business_done),
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .height(52.dp),
        )
        Text(
            stringResource(R.string.business_price_note),
            style = YonimdaText.Caption,
            color = YonimdaColors.Text2,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, style = YonimdaText.Caption.copy(fontWeight = FontWeight.SemiBold), color = YonimdaColors.Text2)
}

/** Labelled input from Qoshish.dc.html (13sp SemiBold label, 1dp border, radius 10, ≥48dp). */
@Composable
private fun FormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    error: String? = null,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    leadingIcon: ImageVector? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FieldLabel(label)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = YonimdaText.Input.copy(fontWeight = FontWeight.SemiBold, color = YonimdaColors.Ink),
            cursorBrush = SolidColor(YonimdaColors.Primary),
            keyboardOptions = KeyboardOptions(capitalization = capitalization, keyboardType = keyboardType, imeAction = imeAction),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = label },
            decorationBox = { inner ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .background(YonimdaColors.Surface, YonimdaShape.Small)
                        .border(
                            if (error != null) 2.dp else 1.dp,
                            if (error != null) YonimdaColors.Closed else YonimdaColors.Border,
                            YonimdaShape.Small,
                        )
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (leadingIcon != null) Icon(leadingIcon, contentDescription = null, tint = YonimdaColors.Text3, modifier = Modifier.size(18.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(placeholder, style = YonimdaText.Input, color = YonimdaColors.Text3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        inner()
                    }
                }
            },
        )
        if (error != null) Text(error, style = YonimdaText.Caption, color = YonimdaColors.Closed)
    }
}
