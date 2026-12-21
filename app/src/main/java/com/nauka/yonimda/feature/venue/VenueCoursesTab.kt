package com.nauka.yonimda.feature.venue

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.model.CourseOut
import com.nauka.yonimda.ui.components.DiscountBadge
import com.nauka.yonimda.ui.components.EmptyState
import com.nauka.yonimda.ui.components.PrimaryButton
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CoursesTab(vm: VenueViewModel, contentPadding: PaddingValues) {
    val state by vm.courses.collectAsStateWithLifecycle()
    var enrollCourseId by rememberSaveable { mutableStateOf<Int?>(null) }
    when (val s = state) {
        null, Load.Loading -> TabLoading()
        is Load.Error -> TabError(s.code, vm::loadCourses)
        is Load.Content -> {
            val data = s.data
            // Selected section id; null = "Barchasi".
            var section by rememberSaveable { mutableStateOf<Int?>(null) }
            val sections = data.sections.filter { sec -> data.items.any { it.sectionId == sec.id } }
            val visible = if (section == null) data.items else data.items.filter { it.sectionId == section }
            PullToRefreshBox(isRefreshing = false, onRefresh = vm::loadCourses) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
                    if (sections.size > 1) {
                        stickyHeader(key = "chips") {
                            val labels = listOf(stringResource(R.string.venue_courses_all)) + sections.map { it.name }
                            StickyChips(
                                labels = labels,
                                selected = if (section == null) 0 else sections.indexOfFirst { it.id == section } + 1,
                                onSelect = { i -> section = if (i == 0) null else sections[i - 1].id },
                            )
                        }
                    }
                    item(key = "updated") { UpdatedLine(data.updatedText) }
                    if (visible.isEmpty()) {
                        item(key = "empty") { EmptyState(Icons.Outlined.School, stringResource(R.string.venue_courses_empty)) }
                    }
                    items(visible, key = { it.id }) { course ->
                        Box(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp)) {
                            CourseCard(course, onEnroll = {
                                vm.prepareEnroll()
                                enrollCourseId = course.id
                            })
                        }
                    }
                }
            }
            enrollCourseId?.let { id ->
                val course = data.items.firstOrNull { it.id == id }
                if (course == null) enrollCourseId = null
                else EnrollSheet(vm, course, onDismiss = {
                    enrollCourseId = null
                    vm.resetEnroll()
                })
            }
        }
    }
}

@Composable
private fun CourseCard(course: CourseOut, onEnroll: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(course.title, style = YonimdaText.CardTitle, color = YonimdaColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val schedule = course.scheduleText?.takeIf { it.isNotBlank() }
                ?: listOfNotNull(course.daysText?.takeIf { it.isNotBlank() }, course.startTime?.takeIf { it.isNotBlank() })
                    .joinToString(" · ").ifBlank { null }
            schedule?.let { MetaLine(Icons.Outlined.CalendarMonth, it, Modifier.padding(top = 8.dp)) }
            listOfNotNull(course.durationText?.takeIf { it.isNotBlank() }, course.groupText?.takeIf { it.isNotBlank() })
                .joinToString(" · ").takeIf { it.isNotBlank() }
                ?.let { MetaLine(Icons.Outlined.Groups, it, Modifier.padding(top = 6.dp)) }
            course.description?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it, style = YonimdaText.Caption, color = YonimdaColors.Text2, maxLines = 3,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(horizontalAlignment = Alignment.End) {
                Text(course.priceText, style = YonimdaText.Price.copy(fontSize = YonimdaText.Price.fontSize * 1.125f), color = YonimdaColors.Ink, maxLines = 1)
                Text(
                    course.priceUnitText.ifBlank { stringResource(R.string.venue_price_per_month) },
                    style = YonimdaText.NavLabel.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                    color = YonimdaColors.Text2,
                )
            }
            course.discountedText?.takeIf { it.isNotBlank() }?.let { DiscountBadge(it) }
            val cd = stringResource(R.string.venue_enroll_cd, course.title)
            Button(
                onClick = onEnroll,
                modifier = Modifier.height(44.dp).semantics { contentDescription = cd },
                shape = YonimdaShape.Small,
                colors = ButtonDefaults.buttonColors(containerColor = YonimdaColors.PrimarySoft, contentColor = YonimdaColors.Primary),
                contentPadding = PaddingValues(horizontal = 14.dp),
            ) { Text(stringResource(R.string.venue_enroll), style = YonimdaText.Label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) }
        }
    }
}

@Composable
private fun MetaLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, tint = YonimdaColors.Text2, modifier = Modifier.size(14.dp))
        Text(text, style = YonimdaText.Caption, color = YonimdaColors.Text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EnrollSheet(vm: VenueViewModel, course: CourseOut, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val submit by vm.enrollSubmit.collectAsStateWithLifecycle()
    val prefill by vm.enrollPrefill.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(prefill) {
        if (name.isBlank()) name = prefill.name
        if (phone.isBlank()) phone = prefill.phone
    }
    val close: () -> Unit = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } }
    val nameOk = name.isNotBlank()
    val phoneOk = phone.count { it.isDigit() } >= 9
    val sending = submit == SubmitState.Sending

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = YonimdaColors.Surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            if (submit == SubmitState.Done) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(64.dp).background(YonimdaColors.OpenSoft, YonimdaShape.Large),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.CheckCircle, null, tint = YonimdaColors.Open, modifier = Modifier.size(36.dp)) }
                    Text(
                        stringResource(R.string.venue_enroll_success_title),
                        style = YonimdaText.SectionTitle, color = YonimdaColors.Ink,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                    Text(
                        stringResource(R.string.venue_enroll_success_text),
                        style = YonimdaText.Body, color = YonimdaColors.Text2, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Text(course.title, style = YonimdaText.Label, color = YonimdaColors.Ink, modifier = Modifier.padding(top = 10.dp))
                    Spacer(Modifier.height(20.dp))
                    PrimaryButton(stringResource(R.string.venue_done), onClick = close, modifier = Modifier.fillMaxWidth())
                }
                return@Column
            }
            SheetTitle(stringResource(R.string.venue_enroll_title))
            Text(course.title, style = YonimdaText.CardTitle, color = YonimdaColors.Ink)
            val meta = listOfNotNull(
                course.scheduleText?.takeIf { it.isNotBlank() },
                "${course.priceText} ${course.priceUnitText.ifBlank { stringResource(R.string.venue_price_per_month) }}",
            ).joinToString(" · ")
            Text(meta, style = YonimdaText.Caption, color = YonimdaColors.Text2, modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
            VenueTextField(
                value = name,
                onValueChange = { name = it.take(100) },
                label = stringResource(R.string.venue_enroll_name),
                error = if (showErrors && !nameOk) stringResource(R.string.venue_enroll_name_error) else null,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                enabled = !sending,
            )
            Spacer(Modifier.height(8.dp))
            VenueTextField(
                value = phone,
                onValueChange = { v -> phone = v.filter { it.isDigit() || it in "+ -()" }.take(20) },
                label = stringResource(R.string.venue_enroll_phone),
                error = if (showErrors && !phoneOk) stringResource(R.string.venue_enroll_phone_error) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                enabled = !sending,
            )
            Spacer(Modifier.height(8.dp))
            VenueTextField(
                value = note,
                onValueChange = { note = it.take(500) },
                label = stringResource(R.string.venue_enroll_note),
                minLines = 2,
                singleLine = false,
                enabled = !sending,
            )
            (submit as? SubmitState.Failed)?.let {
                Text(stringResource(it.message), style = YonimdaText.Secondary, color = YonimdaColors.Closed, modifier = Modifier.padding(top = 8.dp))
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = stringResource(R.string.venue_enroll_submit),
                onClick = {
                    showErrors = true
                    if (nameOk && phoneOk) vm.enroll(course.id, name, phone, note)
                },
                loading = sending,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            )
        }
    }
}
