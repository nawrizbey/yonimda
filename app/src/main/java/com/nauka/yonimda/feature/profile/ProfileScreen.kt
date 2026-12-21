package com.nauka.yonimda.feature.profile

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.BusinessCenter
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.AppLocale
import com.nauka.yonimda.BuildConfig
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.model.CityOut
import com.nauka.yonimda.data.api.model.CityRef
import com.nauka.yonimda.data.api.model.StudentOut
import com.nauka.yonimda.data.api.model.UserOut
import com.nauka.yonimda.feature.auth.formatUzPhone
import com.nauka.yonimda.ui.components.IconWellStyle
import com.nauka.yonimda.ui.components.ListDivider
import com.nauka.yonimda.ui.components.ListGroup
import com.nauka.yonimda.ui.components.ListRow
import com.nauka.yonimda.ui.components.PrimaryButton
import com.nauka.yonimda.ui.components.SectionLabel
import com.nauka.yonimda.ui.components.YonimdaHeader
import com.nauka.yonimda.ui.theme.StatusBarIcons
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme

private val LANGUAGES = listOf(
    "uz" to R.string.onboarding_lang_uz,
    "ru" to R.string.onboarding_lang_ru,
    "en" to R.string.onboarding_lang_en,
)

private enum class ProfileDialog { Language, City, About, Logout }

/** Profile tab (design/Profil.dc.html). */
@Composable
fun ProfileScreen(
    onLogin: () -> Unit,
    onStudent: () -> Unit,
    onAddVenue: () -> Unit,
    onBusiness: () -> Unit,
    onSaved: () -> Unit,
    onHelp: () -> Unit,
) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val vm: ProfileViewModel = viewModel { ProfileViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val currentLang = remember { AppLocale.get(context) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }

    val snackbar = remember { SnackbarHostState() }
    val message = state.message?.let { stringResource(it) }
    LaunchedEffect(message) {
        if (message != null) {
            vm.consumeMessage()
            snackbar.showSnackbar(message)
        }
    }

    var dialog by rememberSaveable { mutableStateOf<ProfileDialog?>(null) }

    Box(Modifier.fillMaxSize()) {
        ProfileContent(
            state = state,
            langLabel = stringResource(LANGUAGES.firstOrNull { it.first == currentLang }?.second ?: R.string.onboarding_lang_uz),
            onLogin = onLogin,
            onLanguage = { dialog = ProfileDialog.Language },
            onCity = {
                if (state.cities.isEmpty()) vm.loadCities()
                dialog = ProfileDialog.City
            },
            onAddVenue = onAddVenue,
            onBusiness = onBusiness,
            onStudent = onStudent,
            onHelp = onHelp,
            onAbout = { dialog = ProfileDialog.About },
            onLogout = { dialog = ProfileDialog.Logout },
        )
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    when (dialog) {
        ProfileDialog.Language -> LanguageDialog(
            selected = currentLang,
            onSelect = { code ->
                dialog = null
                if (code != currentLang) {
                    vm.syncLanguage(code)
                    container.setLanguage(context.findActivity(), code)
                }
            },
            onDismiss = { dialog = null },
        )
        ProfileDialog.City -> CityDialog(
            state = state,
            onSelect = { city ->
                dialog = null
                vm.selectCity(city)
            },
            onRetry = vm::loadCities,
            onDismiss = { dialog = null },
        )
        ProfileDialog.About -> AboutDialog(onDismiss = { dialog = null })
        ProfileDialog.Logout -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(stringResource(R.string.profile_logout_title), style = YonimdaText.SectionTitle) },
            text = { Text(stringResource(R.string.profile_logout_text), style = YonimdaText.Body, color = YonimdaColors.Text2) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    vm.logout()
                }) { Text(stringResource(R.string.profile_logout), style = YonimdaText.Label, color = YonimdaColors.Closed) }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) {
                    Text(stringResource(R.string.profile_cancel), style = YonimdaText.Label, color = YonimdaColors.Primary)
                }
            },
            containerColor = YonimdaColors.Surface,
            shape = YonimdaShape.Large,
        )
        null -> Unit
    }
}

@Composable
private fun ProfileContent(
    state: ProfileUiState,
    langLabel: String,
    onLogin: () -> Unit,
    onLanguage: () -> Unit,
    onCity: () -> Unit,
    onAddVenue: () -> Unit,
    onBusiness: () -> Unit,
    onStudent: () -> Unit,
    onHelp: () -> Unit,
    onAbout: () -> Unit,
    onLogout: () -> Unit,
) {
    StatusBarIcons(darkIcons = false)
    Column(
        Modifier
            .fillMaxSize()
            .background(YonimdaColors.Surface2),
    ) {
        ProfileHeader(state, onLogin)
        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
        ) {
            SectionLabel(stringResource(R.string.profile_section_settings))
            ListGroup {
                ListRow(
                    title = stringResource(R.string.profile_language),
                    icon = Icons.Outlined.Language,
                    value = langLabel,
                    onClick = onLanguage,
                )
                ListDivider()
                ListRow(
                    title = stringResource(R.string.profile_city),
                    icon = Icons.Outlined.LocationOn,
                    value = state.cityName
                        ?: stringResource(R.string.profile_city_default).takeIf { state.citySlug == "urganch" },
                    onClick = onCity,
                )
            }

            SectionLabel(stringResource(R.string.profile_section_venues))
            ListGroup {
                ListRow(
                    title = stringResource(R.string.profile_add_venue),
                    icon = Icons.Rounded.Add,
                    iconStyle = IconWellStyle.Primary,
                    onClick = onAddVenue,
                )
                ListDivider()
                val isOwner = state.user?.isOwner == true
                ListRow(
                    title = stringResource(R.string.profile_business),
                    icon = Icons.Outlined.BusinessCenter,
                    subtitle = if (isOwner) null else stringResource(R.string.profile_business_hint),
                    onClick = if (isOwner) onBusiness else onAddVenue,
                )
            }

            SectionLabel(stringResource(R.string.profile_section_student))
            ListGroup {
                ListRow(
                    title = stringResource(R.string.profile_student_discounts),
                    icon = Icons.Outlined.School,
                    iconStyle = IconWellStyle.Accent,
                    value = stringResource(R.string.profile_qr),
                    onClick = onStudent,
                )
            }

            SectionLabel(stringResource(R.string.profile_section_help))
            ListGroup {
                ListRow(
                    title = stringResource(R.string.profile_help),
                    icon = Icons.AutoMirrored.Outlined.HelpOutline,
                    onClick = onHelp,
                )
                ListDivider()
                ListRow(
                    title = stringResource(R.string.profile_about),
                    icon = Icons.Outlined.Info,
                    onClick = onAbout,
                )
            }

            if (state.loggedIn) {
                Spacer(Modifier.height(16.dp))
                ListGroup {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.Button, onClick = onLogout)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .background(YonimdaColors.ClosedSoft, YonimdaShape.Small),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.Logout,
                                contentDescription = null,
                                tint = YonimdaColors.Closed,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Text(
                            stringResource(R.string.profile_logout),
                            style = YonimdaText.RowTitle,
                            color = YonimdaColors.Closed,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileHeader(state: ProfileUiState, onLogin: () -> Unit) {
    YonimdaHeader {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val user = state.user
            Box(
                Modifier
                    .size(56.dp)
                    .background(YonimdaColors.Surface, YonimdaShape.Large),
                contentAlignment = Alignment.Center,
            ) {
                val initial = user?.name?.trim()?.firstOrNull()?.uppercaseChar()
                if (state.loggedIn && initial != null) {
                    Text(initial.toString(), style = YonimdaText.ScreenTitle, color = YonimdaColors.Primary)
                } else {
                    Icon(
                        Icons.Outlined.Person,
                        contentDescription = null,
                        tint = YonimdaColors.Primary,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                if (!state.loggedIn) {
                    HeaderTitle(stringResource(R.string.profile_guest))
                    HeaderSubtitle(stringResource(R.string.profile_guest_subtitle))
                } else {
                    val phone = formatUzPhone(user?.phone)
                    val name = user?.name?.takeIf { it.isNotBlank() }
                    when {
                        user == null && state.meLoading -> CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(24.dp),
                        )
                        user == null -> {
                            HeaderTitle(stringResource(R.string.profile_title))
                            HeaderSubtitle(stringResource(R.string.profile_me_error))
                        }
                        name != null -> {
                            HeaderTitle(name)
                            HeaderSubtitle(phone)
                        }
                        else -> {
                            HeaderTitle(phone)
                            HeaderSubtitle(stringResource(R.string.profile_no_name))
                        }
                    }
                    user?.student?.let { student ->
                        Spacer(Modifier.height(6.dp))
                        StudentChip(student)
                    }
                }
            }
            if (!state.loggedIn) {
                Box(
                    Modifier
                        .heightIn(min = 48.dp)
                        .padding(vertical = 2.dp)
                        .clip(YonimdaShape.Medium)
                        .background(YonimdaColors.Surface)
                        .clickable(role = Role.Button, onClick = onLogin)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.profile_login), style = YonimdaText.Button, color = YonimdaColors.Primary)
                }
            }
        }
    }
}

@Composable
private fun HeaderTitle(text: String) {
    Text(
        text,
        style = YonimdaText.ScreenTitle,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun HeaderSubtitle(text: String) {
    if (text.isBlank()) return
    Text(text, style = YonimdaText.Secondary, color = YonimdaColors.PrimarySoft2, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun StudentChip(student: StudentOut) {
    val (label, bg, fg) = when (student.status) {
        StudentOut.STATUS_VERIFIED -> Triple(R.string.profile_student_verified, YonimdaColors.Accent, YonimdaColors.Ink)
        StudentOut.STATUS_REJECTED -> Triple(R.string.profile_student_rejected, YonimdaColors.ClosedSoft, YonimdaColors.Closed)
        else -> Triple(R.string.profile_student_pending, YonimdaColors.PrimarySoft2, YonimdaColors.Primary)
    }
    Row(
        Modifier
            .background(bg, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Outlined.School, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
        Text(stringResource(label), style = YonimdaText.Badge, color = fg, maxLines = 1)
    }
}

// ---------------------------------------------------------------- dialogs

@Composable
private fun LanguageDialog(selected: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_choose_language), style = YonimdaText.SectionTitle) },
        text = {
            Column(Modifier.selectableGroup()) {
                LANGUAGES.forEach { (code, label) ->
                    ChoiceRow(stringResource(label), code == selected) { onSelect(code) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.profile_cancel), style = YonimdaText.Label, color = YonimdaColors.Primary)
            }
        },
        containerColor = YonimdaColors.Surface,
        shape = YonimdaShape.Large,
    )
}

@Composable
private fun CityDialog(
    state: ProfileUiState,
    onSelect: (CityOut) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_choose_city), style = YonimdaText.SectionTitle) },
        text = {
            when {
                state.cities.isNotEmpty() -> Column(
                    Modifier
                        .selectableGroup()
                        .verticalScroll(rememberScrollState()),
                ) {
                    state.cities.forEach { city ->
                        ChoiceRow(city.name, city.slug == state.citySlug) { onSelect(city) }
                    }
                }
                state.citiesLoading -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(96.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = YonimdaColors.Primary, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
                }
                else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.profile_city_error), style = YonimdaText.Body, color = YonimdaColors.Text2)
                    PrimaryButton(stringResource(R.string.ui_retry), onClick = onRetry)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.profile_cancel), style = YonimdaText.Label, color = YonimdaColors.Primary)
            }
        },
        containerColor = YonimdaColors.Surface,
        shape = YonimdaShape.Large,
    )
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(YonimdaShape.Small)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(selectedColor = YonimdaColors.Primary, unselectedColor = YonimdaColors.Text3),
        )
        Text(label, style = YonimdaText.RowTitle, color = YonimdaColors.Ink)
    }
}

@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_about), style = YonimdaText.SectionTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.help_about_text), style = YonimdaText.Body, color = YonimdaColors.Ink)
                Text(
                    stringResource(R.string.help_version, BuildConfig.VERSION_NAME),
                    style = YonimdaText.Secondary,
                    color = YonimdaColors.Text2,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.profile_close), style = YonimdaText.Label, color = YonimdaColors.Primary)
            }
        },
        containerColor = YonimdaColors.Surface,
        shape = YonimdaShape.Large,
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun ProfileGuestPreview() {
    YonimdaTheme {
        ProfileContent(
            state = ProfileUiState(citySlug = "urganch", cities = listOf(CityOut(1, "urganch", "Urganch"))),
            langLabel = "Oʻzbekcha",
            onLogin = {}, onLanguage = {}, onCity = {}, onAddVenue = {}, onBusiness = {}, onStudent = {},
            onHelp = {}, onAbout = {}, onLogout = {},
        )
    }
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun ProfileUserPreview() {
    YonimdaTheme {
        ProfileContent(
            state = ProfileUiState(
                loggedIn = true,
                citySlug = "urganch",
                user = UserOut(
                    id = 3, phone = "+998900000002", name = "Dilnoza R.", city = CityRef("urganch", "Urganch"),
                    student = StudentOut(fullName = "Dilnoza R.", university = "UrDU", courseYear = 1, status = "verified"),
                ),
            ),
            langLabel = "Oʻzbekcha",
            onLogin = {}, onLanguage = {}, onCity = {}, onAddVenue = {}, onBusiness = {}, onStudent = {},
            onHelp = {}, onAbout = {}, onLogout = {},
        )
    }
}
