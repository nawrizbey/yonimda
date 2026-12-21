package com.nauka.yonimda.feature.venue

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.model.ReviewOut
import com.nauka.yonimda.data.api.model.ReviewsOut
import com.nauka.yonimda.ui.components.EmptyState
import com.nauka.yonimda.ui.components.NetworkImage
import com.nauka.yonimda.ui.components.PhotoPlaceholder
import com.nauka.yonimda.ui.components.PrimaryButton
import com.nauka.yonimda.ui.components.RatingPill
import com.nauka.yonimda.ui.components.SecondaryButton
import com.nauka.yonimda.ui.components.SectionLabel
import com.nauka.yonimda.ui.components.SoftPill
import com.nauka.yonimda.ui.components.formatRating
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReviewsTab(vm: VenueViewModel, contentPadding: PaddingValues, onLogin: () -> Unit) {
    val ui by vm.reviews.collectAsStateWithLifecycle()
    val loggedIn by vm.isLoggedIn.collectAsStateWithLifecycle()
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<Pair<List<String>, Int>?>(null) }
    val s = ui ?: ReviewsUi()

    when (val load = s.load) {
        Load.Loading -> TabLoading()
        is Load.Error -> TabError(load.code, vm::loadReviews)
        is Load.Content -> {
            val data = load.data
            val listState = rememberLazyListState()
            LaunchedEffect(listState) {
                snapshotFlow {
                    val info = listState.layoutInfo
                    val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                    (last >= info.totalItemsCount - 3) to info.totalItemsCount
                }.distinctUntilChanged().filter { it.first }.collect { vm.loadMoreReviews() }
            }
            PullToRefreshBox(isRefreshing = false, onRefresh = vm::loadReviews) {
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = contentPadding) {
                    item(key = "summary") {
                        Summary(
                            data = data,
                            hasMine = data.myReview != null,
                            onWrite = { if (loggedIn) { vm.resetReviewSubmit(); sheetOpen = true } else onLogin() },
                            modifier = Modifier.padding(horizontal = 20.dp).padding(top = 12.dp),
                        )
                    }
                    if (data.photos.isNotEmpty()) {
                        item(key = "photos") {
                            PhotosGrid(
                                photos = data.photos,
                                count = maxOf(data.photoCount, data.photos.size),
                                onOpen = { viewer = data.photos to it },
                                modifier = Modifier.padding(horizontal = 20.dp),
                            )
                        }
                    }
                    item(key = "latest") {
                        SectionLabel(stringResource(R.string.venue_reviews_latest), modifier = Modifier.padding(horizontal = 20.dp))
                    }
                    if (s.items.isEmpty()) {
                        item(key = "empty") {
                            EmptyState(Icons.Outlined.RateReview, stringResource(R.string.venue_reviews_empty))
                        }
                    }
                    items(s.items, key = { it.id }) { review ->
                        ReviewCard(
                            review,
                            onPhoto = { i -> viewer = review.photos to i },
                            modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 8.dp),
                        )
                    }
                    if (s.loadingMore) {
                        item(key = "more-loading") {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(28.dp), color = YonimdaColors.Primary, strokeWidth = 3.dp)
                            }
                        }
                    } else if (s.moreError && s.items.size < s.total) {
                        item(key = "more-retry") {
                            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                TextButton(onClick = vm::loadMoreReviews) {
                                    Text(stringResource(R.string.venue_load_more), style = YonimdaText.Label, color = YonimdaColors.Primary)
                                }
                            }
                        }
                    }
                }
            }
            if (sheetOpen) {
                ReviewSheet(vm, mine = data.myReview, onDismiss = { sheetOpen = false })
            }
        }
    }
    viewer?.let { (photos, i) -> PhotoViewer(photos, i, onDismiss = { viewer = null }) }
}

@Composable
private fun Summary(data: ReviewsOut, hasMine: Boolean, onWrite: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .border(1.dp, YonimdaColors.Border, YonimdaShape.Large)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.width(92.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    if (data.ratingCount > 0) formatRating(data.rating) else "—",
                    style = YonimdaText.Display.copy(fontSize = 44.sp, lineHeight = 48.sp),
                    color = YonimdaColors.Ink,
                )
                Text(
                    pluralStringResource(R.plurals.venue_reviews_count, data.ratingCount, data.ratingCount),
                    style = YonimdaText.Caption,
                    color = YonimdaColors.Text2,
                )
            }
            val counts = (5 downTo 1).map { it to (data.distribution[it.toString()] ?: 0) }
            val total = counts.sumOf { it.second }.coerceAtLeast(1)
            Column(Modifier.weight(1f)) {
                counts.forEach { (star, n) ->
                    val cd = stringResource(R.string.venue_reviews_distribution_cd, star, n)
                    Row(
                        Modifier.height(16.dp).fillMaxWidth().clearAndSetSemantics { contentDescription = cd },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(star.toString(), style = YonimdaText.Badge, color = YonimdaColors.Text2, modifier = Modifier.width(8.dp))
                        Box(
                            Modifier
                                .weight(1f)
                                .height(6.dp)
                                .background(YonimdaColors.Border2, RoundedCornerShape(3.dp))
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(n.toFloat() / total)
                                    .height(6.dp)
                                    .background(YonimdaColors.Primary, RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }
            }
        }
        SecondaryButton(
            text = stringResource(if (hasMine) R.string.venue_reviews_edit else R.string.venue_reviews_write),
            onClick = onWrite,
            icon = Icons.Outlined.Edit,
            modifier = Modifier.padding(top = 12.dp).fillMaxWidth(),
        )
    }
}

@Composable
private fun PhotosGrid(photos: List<String>, count: Int, onOpen: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(stringResource(R.string.venue_reviews_photos), modifier = Modifier.weight(1f))
            Text(stringResource(R.string.venue_reviews_photos_count, count), style = YonimdaText.Caption, color = YonimdaColors.Text2)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val shown = photos.take(4)
            val extra = count - 3
            for (i in 0 until 4) {
                val tileMod = Modifier.weight(1f).height(78.dp).clip(YonimdaShape.Medium)
                when {
                    i == 3 && extra > 1 && photos.size >= 4 -> {
                        val cd = stringResource(R.string.venue_reviews_more_photos_cd, extra)
                        Box(
                            tileMod
                                .background(YonimdaColors.Ink)
                                .clickable(role = Role.Button) { onOpen(3) }
                                .clearAndSetSemantics { contentDescription = cd },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("+$extra", style = YonimdaText.Price.copy(fontSize = 20.sp, lineHeight = 24.sp), color = Color.White)
                        }
                    }
                    i < shown.size -> NetworkImage(
                        url = shown[i],
                        contentDescription = stringResource(R.string.venue_photo_cd, i + 1, count),
                        modifier = tileMod.clickable(role = Role.Image) { onOpen(i) },
                        placeholder = { PhotoPlaceholder(Modifier.fillMaxSize()) },
                    )
                    else -> Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ReviewCard(review: ReviewOut, onPhoto: (Int) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .border(1.dp, if (review.isMine) YonimdaColors.Primary else YonimdaColors.Border, YonimdaShape.Large)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(36.dp).background(YonimdaColors.PrimarySoft, YonimdaShape.Small),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    review.initial.ifBlank { review.authorName.take(1) }.uppercase(),
                    style = YonimdaText.Button,
                    color = YonimdaColors.Primary,
                )
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(review.authorName, style = YonimdaText.Label, color = YonimdaColors.Ink, maxLines = 1)
                    if (review.isMine) SoftPill(stringResource(R.string.venue_reviews_mine))
                }
                Text(review.createdText, style = YonimdaText.Caption, color = YonimdaColors.Text2)
            }
            RatingPill(review.rating.toDouble(), large = true, modifier = Modifier.semantics {
                contentDescription = review.rating.toString()
            })
        }
        review.text?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = YonimdaText.Secondary.copy(lineHeight = 20.sp), color = YonimdaColors.Ink)
        }
        if (review.photos.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(review.photos) { i, url ->
                    NetworkImage(
                        url = url,
                        contentDescription = stringResource(R.string.venue_photo_cd, i + 1, review.photos.size),
                        modifier = Modifier.size(64.dp).clickable(role = Role.Image) { onPhoto(i) },
                        shape = YonimdaShape.Small,
                    )
                }
            }
        }
    }
}

// ---------------- write / edit sheet ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReviewSheet(vm: VenueViewModel, mine: ReviewOut?, onDismiss: () -> Unit) {
    val isEdit = mine != null
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val submit by vm.reviewSubmit.collectAsStateWithLifecycle()
    var rating by rememberSaveable { mutableStateOf(mine?.rating ?: 0) }
    var text by rememberSaveable { mutableStateOf(mine?.text.orEmpty()) }
    val newPhotos = remember { mutableStateListOf<Uri>() }
    var clearOld by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val sending = submit == SubmitState.Sending
    val close: () -> Unit = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } }

    LaunchedEffect(submit) {
        if (submit == SubmitState.Done) {
            vm.resetReviewSubmit()
            close()
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(MAX_REVIEW_PHOTOS)
    ) { uris ->
        val room = MAX_REVIEW_PHOTOS - newPhotos.size
        newPhotos.addAll(uris.filter { it !in newPhotos }.take(room))
    }

    ModalBottomSheet(onDismissRequest = { if (!sending) onDismiss() }, sheetState = sheetState, containerColor = YonimdaColors.Surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
        ) {
            SheetTitle(stringResource(if (isEdit) R.string.venue_review_title_edit else R.string.venue_review_title_new))
            Text(stringResource(R.string.venue_review_rating_label), style = YonimdaText.Caption, color = YonimdaColors.Text2)
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (star in 1..5) {
                    val cd = stringResource(R.string.venue_review_star_cd, star)
                    IconButton(
                        onClick = { rating = star },
                        enabled = !sending,
                        modifier = Modifier.semantics { selected = rating == star; contentDescription = cd },
                    ) {
                        Icon(
                            if (star <= rating) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            contentDescription = null,
                            tint = if (star <= rating) YonimdaColors.Accent else YonimdaColors.BorderDisabled,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            VenueTextField(
                value = text,
                onValueChange = { text = it.take(2000) },
                label = stringResource(R.string.venue_review_text_hint),
                minLines = 4,
                singleLine = false,
                enabled = !sending,
            )

            // Old photos (edit): the API keeps them unless new ones are sent or they are cleared.
            val oldPhotos = mine?.photos.orEmpty()
            if (isEdit && oldPhotos.isNotEmpty() && !clearOld && newPhotos.isEmpty()) {
                Row(Modifier.padding(top = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.venue_review_old_photos), style = YonimdaText.Caption, color = YonimdaColors.Text2, modifier = Modifier.weight(1f))
                    TextButton(onClick = { clearOld = true }, enabled = !sending) {
                        Text(stringResource(R.string.venue_review_clear_photos), style = YonimdaText.Label, color = YonimdaColors.Closed)
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(oldPhotos) { url -> NetworkImage(url, Modifier.size(72.dp), shape = YonimdaShape.Medium) }
                }
            }

            Text(
                stringResource(R.string.venue_review_photos_limit, MAX_REVIEW_PHOTOS),
                style = YonimdaText.Caption,
                color = YonimdaColors.Text2,
                modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(newPhotos.toList(), key = { it.toString() }) { uri ->
                    Box(Modifier.size(72.dp)) {
                        NetworkImage(uri.toString(), Modifier.size(72.dp), shape = YonimdaShape.Medium)
                        val cd = stringResource(R.string.venue_review_remove_photo)
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(48.dp)
                                .clickable(enabled = !sending, role = Role.Button) { newPhotos.remove(uri) }
                                .semantics { contentDescription = cd },
                            contentAlignment = Alignment.TopEnd,
                        ) {
                            Box(
                                Modifier.padding(4.dp).size(22.dp).background(YonimdaColors.Ink.copy(alpha = 0.75f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { Icon(Icons.Rounded.Close, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
                        }
                    }
                }
                if (newPhotos.size < MAX_REVIEW_PHOTOS) {
                    item(key = "add") {
                        val cd = stringResource(R.string.venue_review_add_photos)
                        Box(
                            Modifier
                                .size(72.dp)
                                .clip(YonimdaShape.Medium)
                                .background(YonimdaColors.PrimarySoft)
                                .clickable(enabled = !sending, role = Role.Button) {
                                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                                .semantics { contentDescription = cd },
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Outlined.AddPhotoAlternate, null, tint = YonimdaColors.Primary, modifier = Modifier.size(26.dp)) }
                    }
                }
            }
            if (isEdit && oldPhotos.isNotEmpty() && newPhotos.isNotEmpty()) {
                Text(
                    stringResource(R.string.venue_review_new_photos_replace),
                    style = YonimdaText.Caption,
                    color = YonimdaColors.Text2,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }

            (submit as? SubmitState.Failed)?.let {
                Text(
                    stringResource(it.message),
                    style = YonimdaText.Secondary.copy(fontWeight = FontWeight.SemiBold),
                    color = YonimdaColors.Closed,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = stringResource(if (isEdit) R.string.venue_review_save else R.string.venue_review_submit),
                onClick = { vm.submitReview(context, isEdit, rating, text, newPhotos.toList(), clearOld) },
                enabled = rating in 1..5,
                loading = sending,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            )
            if (isEdit) {
                TextButton(
                    onClick = { confirmDelete = true },
                    enabled = !sending,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp).height(48.dp),
                ) {
                    Icon(Icons.Outlined.Delete, null, tint = YonimdaColors.Closed, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.venue_review_delete), style = YonimdaText.Label, color = YonimdaColors.Closed)
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.venue_review_delete_confirm), style = YonimdaText.CardTitle) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; vm.deleteReview() }) {
                    Text(stringResource(R.string.venue_delete), color = YonimdaColors.Closed, style = YonimdaText.Label)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.venue_cancel), color = YonimdaColors.Primary, style = YonimdaText.Label)
                }
            },
            containerColor = YonimdaColors.Surface,
        )
    }
}
