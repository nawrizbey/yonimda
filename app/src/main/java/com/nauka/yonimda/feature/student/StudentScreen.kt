package com.nauka.yonimda.feature.student

import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.ApiErrors
import com.nauka.yonimda.data.api.model.StudentOut
import com.nauka.yonimda.ui.components.EmptyState
import com.nauka.yonimda.ui.components.ErrorState
import com.nauka.yonimda.ui.components.ListDivider
import com.nauka.yonimda.ui.components.ListGroup
import com.nauka.yonimda.ui.components.LoadingState
import com.nauka.yonimda.ui.components.NetworkImage
import com.nauka.yonimda.ui.components.PrimaryButton
import com.nauka.yonimda.ui.components.SecondaryButton
import com.nauka.yonimda.ui.components.SectionLabel
import com.nauka.yonimda.ui.components.TopBarStyle
import com.nauka.yonimda.ui.components.VenueCardItem
import com.nauka.yonimda.ui.components.YonimdaTopBar
import com.nauka.yonimda.ui.components.apiErrorText
import com.nauka.yonimda.ui.components.toUi
import com.nauka.yonimda.ui.theme.BarlowSemiCondensed
import com.nauka.yonimda.ui.theme.StatusBarIcons
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import kotlinx.coroutines.delay

@Composable
fun StudentScreen(onBack: () -> Unit, onLogin: () -> Unit, onVenue: (Int) -> Unit = {}) {
    val container = LocalAppContainer.current
    val appContext = LocalContext.current.applicationContext
    val vm: StudentViewModel = viewModel { StudentViewModel(container, appContext) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val loggedIn by container.session.isLoggedIn.collectAsStateWithLifecycle(initialValue = container.session.isLoggedInNow)

    StatusBarIcons(darkIcons = true)

    // First load + silent re-check on every resume (e.g. pending → verified, or back from login).
    LifecycleResumeEffect(loggedIn) {
        vm.load(silent = vm.ui.value !is StudentUi.Loading)
        onPauseOrDispose { }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(YonimdaColors.Surface2)
    ) {
        YonimdaTopBar(
            title = stringResource(R.string.student_title),
            subtitle = stringResource(
                if (ui is StudentUi.Form) R.string.student_subtitle_form else R.string.student_subtitle
            ),
            onBack = onBack,
            style = TopBarStyle.White,
        )
        Box(Modifier.weight(1f)) {
            when (val s = ui) {
                StudentUi.Loading -> LoadingState()
                StudentUi.Guest -> EmptyState(
                    icon = Icons.Outlined.School,
                    title = stringResource(R.string.student_guest_title),
                    subtitle = stringResource(R.string.student_guest_text),
                    actionLabel = stringResource(R.string.student_login),
                    onAction = onLogin,
                )
                is StudentUi.Error -> ErrorState(
                    message = apiErrorText(s.code),
                    onRetry = { vm.load() },
                    isNetwork = s.code == ApiErrors.NETWORK,
                )
                StudentUi.Form -> StudentFormContent(vm)
                is StudentUi.Pending -> StatusContent(s.student, rejected = false, onResubmit = {})
                is StudentUi.Rejected -> StatusContent(s.student, rejected = true, onResubmit = vm::resubmit)
                is StudentUi.Verified -> VerifiedContent(s.student, vm, onVenue)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------
// Verified: rotating QR card (Chegirma.dc.html)
// ---------------------------------------------------------------------------------------

@Composable
private fun VerifiedContent(student: StudentOut, vm: StudentViewModel, onVenue: (Int) -> Unit) {
    val qrState by vm.qr.collectAsStateWithLifecycle()
    val discounts by vm.discounts.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    MaxBrightnessEffect()
    LaunchedEffect(vm, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.runQrLoop() }
    }
    val now by produceState(SystemClock.elapsedRealtime()) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(1_000L - (value % 1_000L).coerceAtMost(999L))
        }
    }

    val qr = qrState.qr
    val name = qr?.fullName?.takeIf { it.isNotBlank() } ?: student.fullName
    val university = qr?.university?.takeIf { it.isNotBlank() } ?: student.university
    val course = qr?.courseYear ?: student.courseYear

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StudentCard(name, university, course)

        // Blue QR card
        Column(
            Modifier
                .fillMaxWidth()
                .background(YonimdaColors.Primary, RoundedCornerShape(20.dp))
                .padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val chipText = when {
                discounts.percent != null && !discounts.note.isNullOrBlank() ->
                    stringResource(R.string.student_discount_chip, discounts.percent!!, discounts.note!!)
                discounts.percent != null -> stringResource(R.string.student_discount_chip_short, discounts.percent!!)
                // Offer-only venue (no percent): show the offer text ("Choy bepul").
                !discounts.note.isNullOrBlank() -> discounts.note!!
                else -> stringResource(R.string.student_discount_generic)
            }
            AccentChip(chipText)
            Box(
                Modifier
                    .background(Color.White, YonimdaShape.Large)
                    .padding(10.dp)
                    .size(216.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (qr != null && qr.token.isNotBlank()) {
                    QrImage(
                        token = qr.token,
                        contentDescription = stringResource(R.string.student_qr_cd),
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (qrState.error != null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = YonimdaColors.Text3, modifier = Modifier.size(28.dp))
                        Text(
                            stringResource(R.string.student_qr_error),
                            style = YonimdaText.Secondary,
                            color = YonimdaColors.Text2,
                            textAlign = TextAlign.Center,
                        )
                    }
                } else {
                    CircularProgressIndicator(color = YonimdaColors.Primary)
                }
            }
            Text(
                qr?.code ?: "YON · ····",
                style = YonimdaText.Price.copy(
                    fontFamily = BarlowSemiCondensed,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    lineHeight = 26.sp,
                    letterSpacing = 0.12.em,
                ),
                color = Color.White,
            )
            val left = qrState.secondsLeft(now)
            val infoText = when {
                qr == null -> stringResource(R.string.student_show_cashier_static)
                left <= 0 -> stringResource(R.string.student_refreshing)
                else -> stringResource(R.string.student_show_cashier, "%d:%02d".format(left / 60, left % 60))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Outlined.Schedule, contentDescription = null, tint = YonimdaColors.PrimarySoft2, modifier = Modifier.size(16.dp))
                Text(infoText, style = YonimdaText.Secondary, color = YonimdaColors.PrimarySoft2, textAlign = TextAlign.Center)
            }
        }

        // Footer notes
        ListGroup {
            if (!discounts.hours.isNullOrBlank()) {
                NoteRow(Icons.Outlined.Schedule, stringResource(R.string.student_hours, discounts.hours!!))
                ListDivider()
            }
            NoteRow(Icons.Outlined.Visibility, stringResource(R.string.student_note_scan))
            ListDivider()
            NoteRow(Icons.Outlined.VerifiedUser, stringResource(R.string.student_note_verify))
        }

        // Venues with a discount
        SectionLabel(stringResource(R.string.student_discounts_title), Modifier.padding(top = 4.dp))
        when {
            discounts.loading -> Box(Modifier.fillMaxWidth().height(96.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = YonimdaColors.Primary)
            }
            discounts.error != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(apiErrorText(discounts.error), style = YonimdaText.Body, color = YonimdaColors.Text2)
                SecondaryButton(stringResource(R.string.ui_retry), onClick = vm::loadDiscounts, icon = Icons.Rounded.Refresh)
            }
            discounts.items.isEmpty() -> Text(
                stringResource(R.string.student_discounts_empty),
                style = YonimdaText.Body,
                color = YonimdaColors.Text2,
            )
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                discounts.items.forEach { venue ->
                    VenueCardItem(card = venue.toUi(), onClick = { onVenue(venue.id) })
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun StudentCard(name: String, university: String, course: Int?) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(YonimdaColors.Surface, YonimdaShape.Large)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .background(YonimdaColors.Primary, YonimdaShape.Medium),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Badge, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = YonimdaText.Button, color = YonimdaColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (course != null) stringResource(R.string.student_uni_course, university, course) else university,
                style = YonimdaText.Caption,
                color = YonimdaColors.Text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        VerifiedChip(stringResource(R.string.student_verified))
    }
}

@Composable
private fun VerifiedChip(text: String) {
    Row(
        Modifier
            .height(26.dp)
            .background(YonimdaColors.OpenSoft, RoundedCornerShape(7.dp))
            .padding(start = 6.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = YonimdaColors.Open, modifier = Modifier.size(15.dp))
        Text(text, style = YonimdaText.Caption.copy(fontWeight = FontWeight.Bold), color = YonimdaColors.Open, maxLines = 1)
    }
}

@Composable
private fun AccentChip(text: String) {
    Row(
        Modifier
            .height(22.dp)
            .background(YonimdaColors.Accent, YonimdaShape.Badge)
            .padding(start = 5.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(Icons.Outlined.Sell, contentDescription = null, tint = YonimdaColors.Ink, modifier = Modifier.size(12.dp))
        Text(text, style = YonimdaText.Badge, color = YonimdaColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NoteRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = YonimdaColors.Primary, modifier = Modifier.size(20.dp))
        Text(text, style = YonimdaText.Body.copy(lineHeight = 19.sp), color = YonimdaColors.Ink, modifier = Modifier.weight(1f))
    }
}

// ---------------------------------------------------------------------------------------
// Pending / rejected
// ---------------------------------------------------------------------------------------

@Composable
private fun StatusContent(student: StudentOut, rejected: Boolean, onResubmit: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(YonimdaColors.Surface, YonimdaShape.Large)
                .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier
                    .size(64.dp)
                    .background(
                        if (rejected) YonimdaColors.ClosedSoft else YonimdaColors.PrimarySoft,
                        RoundedCornerShape(18.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (rejected) Icons.Outlined.ErrorOutline else Icons.Outlined.HourglassTop,
                    contentDescription = null,
                    tint = if (rejected) YonimdaColors.Closed else YonimdaColors.Primary,
                    modifier = Modifier.size(30.dp),
                )
            }
            Text(
                stringResource(if (rejected) R.string.student_rejected_title else R.string.student_pending_title),
                style = YonimdaText.SectionTitle,
                color = YonimdaColors.Ink,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            if (rejected && !student.rejectReason.isNullOrBlank()) {
                Text(
                    stringResource(R.string.student_rejected_reason, student.rejectReason),
                    style = YonimdaText.Body.copy(fontWeight = FontWeight.SemiBold),
                    color = YonimdaColors.Closed,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                stringResource(if (rejected) R.string.student_rejected_text else R.string.student_pending_text),
                style = YonimdaText.Body,
                color = YonimdaColors.Text2,
                textAlign = TextAlign.Center,
            )
        }
        if (student.fullName.isNotBlank()) {
            StudentSummary(student)
        }
        if (rejected) {
            PrimaryButton(
                stringResource(R.string.student_resubmit),
                onClick = onResubmit,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            )
        }
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun StudentSummary(student: StudentOut) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(YonimdaColors.Surface, YonimdaShape.Large)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .background(YonimdaColors.PrimarySoft, YonimdaShape.Medium),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Badge, contentDescription = null, tint = YonimdaColors.Primary, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(student.fullName, style = YonimdaText.Button, color = YonimdaColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val c = student.courseYear
            Text(
                if (c != null) stringResource(R.string.student_uni_course, student.university, c) else student.university,
                style = YonimdaText.Caption,
                color = YonimdaColors.Text2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------
// Verification form
// ---------------------------------------------------------------------------------------

@Composable
private fun StudentFormContent(vm: StudentViewModel) {
    val form by vm.form.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> vm.setPhoto(uri) }
    val pickPhoto = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val required = stringResource(R.string.student_required)

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
                Icon(Icons.Outlined.School, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.student_form_title),
                    style = YonimdaText.Button,
                    color = YonimdaColors.Ink,
                    modifier = Modifier.semantics { heading() },
                )
                Text(stringResource(R.string.student_form_text), style = YonimdaText.Secondary, color = YonimdaColors.Ink)
            }
        }

        FormCard {
            LabeledField(
                label = stringResource(R.string.student_full_name),
                value = form.fullName,
                onValueChange = vm::setName,
                placeholder = stringResource(R.string.student_full_name_hint),
                error = if (form.showErrors && !form.nameValid) required else null,
                capitalization = KeyboardCapitalization.Words,
            )
            LabeledField(
                label = stringResource(R.string.student_university),
                value = form.university,
                onValueChange = vm::setUniversity,
                placeholder = stringResource(R.string.student_university_hint),
                error = if (form.showErrors && !form.universityValid) required else null,
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            )
            FieldLabel(stringResource(R.string.student_course))
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                (1..6).forEach { year ->
                    val selected = form.courseYear == year
                    val cd = stringResource(R.string.student_course_n, year)
                    Box(
                        Modifier
                            .weight(1f)
                            .height(48.dp)
                            .background(if (selected) YonimdaColors.Primary else YonimdaColors.Surface, YonimdaShape.Small)
                            .border(1.dp, if (selected) YonimdaColors.Primary else YonimdaColors.Border, YonimdaShape.Small)
                            .selectable(selected = selected, role = Role.RadioButton, onClick = { vm.setCourse(year) })
                            .semantics { contentDescription = cd },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            year.toString(),
                            style = YonimdaText.Button,
                            color = if (selected) Color.White else YonimdaColors.Ink,
                        )
                    }
                }
            }
        }

        FormCard {
            FieldLabel(stringResource(R.string.student_card_photo))
            Text(stringResource(R.string.student_card_photo_hint), style = YonimdaText.Caption, color = YonimdaColors.Text2)
            val photo = form.photo
            if (photo != null) {
                NetworkImage(
                    url = photo.toString(),
                    contentDescription = stringResource(R.string.student_photo_cd),
                    shape = YonimdaShape.Medium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1.6f)
                        .clickable(role = Role.Button, onClick = pickPhoto),
                )
                SecondaryButton(
                    stringResource(R.string.student_change_photo),
                    onClick = pickPhoto,
                    icon = Icons.Outlined.AddPhotoAlternate,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                val missing = form.showErrors
                Column(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(2.2f)
                        .background(YonimdaColors.PrimarySoft, YonimdaShape.Medium)
                        .border(
                            if (missing) 2.dp else 1.dp,
                            if (missing) YonimdaColors.Closed else YonimdaColors.Border,
                            YonimdaShape.Medium,
                        )
                        .clickable(role = Role.Button, onClick = pickPhoto),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                ) {
                    Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = null, tint = YonimdaColors.Primary, modifier = Modifier.size(32.dp))
                    Text(stringResource(R.string.student_pick_photo), style = YonimdaText.Label, color = YonimdaColors.Primary)
                }
                if (missing) {
                    Text(stringResource(R.string.student_photo_required), style = YonimdaText.Caption, color = YonimdaColors.Closed)
                }
            }
        }

        form.error?.let { code ->
            val msg = when (code) {
                "photo_too_large", "file_too_large" -> stringResource(R.string.student_err_photo_too_large)
                StudentViewModel.ERR_INVALID_PHOTO, "invalid_image" -> stringResource(R.string.student_err_invalid_photo)
                ApiErrors.NETWORK -> apiErrorText(code)
                else -> stringResource(R.string.student_err_submit)
            }
            Text(msg, style = YonimdaText.Body, color = YonimdaColors.Closed)
        }

        PrimaryButton(
            text = stringResource(R.string.student_submit),
            onClick = vm::submit,
            loading = form.submitting,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        )
        Text(
            stringResource(R.string.student_note_verify),
            style = YonimdaText.Caption,
            color = YonimdaColors.Text2,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

@Composable
private fun FormCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(YonimdaColors.Surface, YonimdaShape.Large)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun FieldLabel(text: String) {
    Text(text, style = YonimdaText.Caption.copy(fontWeight = FontWeight.SemiBold), color = YonimdaColors.Text2)
}

/** Labelled 44dp input from the designs (label 13sp SemiBold, 1dp border, radius 10). */
@Composable
private fun LabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    error: String? = null,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    imeAction: ImeAction = ImeAction.Next,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        FieldLabel(label)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = YonimdaText.Input.copy(fontWeight = FontWeight.SemiBold, color = YonimdaColors.Ink),
            cursorBrush = SolidColor(YonimdaColors.Primary),
            keyboardOptions = KeyboardOptions(capitalization = capitalization, imeAction = imeAction),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = label },
            decorationBox = { inner ->
                Box(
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
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) {
                        Text(placeholder, style = YonimdaText.Input, color = YonimdaColors.Text3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    inner()
                }
            },
        )
        if (error != null) Text(error, style = YonimdaText.Caption, color = YonimdaColors.Closed)
    }
}

