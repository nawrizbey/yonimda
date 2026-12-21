package com.nauka.yonimda.feature.saved

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.data.api.ApiErrors
import com.nauka.yonimda.data.api.model.VenueCard
import com.nauka.yonimda.ui.components.ChipItem
import com.nauka.yonimda.ui.components.EmptyState
import com.nauka.yonimda.ui.components.ErrorState
import com.nauka.yonimda.ui.components.FilterChipRow
import com.nauka.yonimda.ui.components.LoadingState
import com.nauka.yonimda.ui.components.VenueCardItem
import com.nauka.yonimda.ui.components.toUi
import com.nauka.yonimda.ui.components.YonimdaHeader
import com.nauka.yonimda.ui.components.apiErrorText
import com.nauka.yonimda.ui.theme.StatusBarIcons
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaText

private const val ALL = "__all__"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedScreen(onVenue: (Int) -> Unit, onLogin: () -> Unit) {
    val container = LocalAppContainer.current
    val vm: SavedViewModel = viewModel { SavedViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val loggedIn by container.session.isLoggedIn.collectAsStateWithLifecycle(initialValue = container.session.isLoggedInNow)
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current

    StatusBarIcons(darkIcons = false)

    LifecycleResumeEffect(loggedIn) {
        vm.refresh()
        onPauseOrDispose { }
    }

    LaunchedEffect(vm) {
        vm.events.collect { event ->
            when (event) {
                is SavedEvent.Removed -> {
                    snackbar.currentSnackbarData?.dismiss()
                    val result = snackbar.showSnackbar(
                        message = resources.getString(R.string.saved_removed, event.venue.name),
                        actionLabel = resources.getString(R.string.saved_undo),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) vm.undo(event.venue)
                }
                SavedEvent.RemoveFailed -> {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(resources.getString(R.string.saved_remove_failed))
                }
            }
        }
    }

    Scaffold(
        containerColor = YonimdaColors.Surface2,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            SavedHeader(count = if (state.loggedIn && !state.loading) state.items.size else null)
            when {
                !state.loggedIn -> GuestState(onLogin)
                state.loading -> LoadingState()
                state.error != null -> ErrorState(
                    message = apiErrorText(state.error),
                    onRetry = { vm.refresh() },
                    isNetwork = state.error == ApiErrors.NETWORK,
                )
                else -> SavedContent(
                    state = state,
                    onRefresh = { vm.refresh(pull = true) },
                    onCategory = vm::selectCategory,
                    onVenue = onVenue,
                    onRemove = vm::remove,
                )
            }
        }
    }
}

@Composable
private fun SavedHeader(count: Int?) {
    YonimdaHeader(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(62.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.saved_title),
                    style = YonimdaText.ScreenTitle.copy(fontSize = 32.sp, lineHeight = 40.sp),
                    color = YonimdaColors.OnPrimary,
                    modifier = Modifier.semantics { heading() },
                )
                if (count != null) {
                    Text(
                        pluralStringResource(R.plurals.saved_count, count, count),
                        style = YonimdaText.Body,
                        color = YonimdaColors.PrimarySoft2,
                    )
                }
            }
            Icon(
                Icons.Rounded.BookmarkBorder,
                contentDescription = null,
                tint = YonimdaColors.Accent,
                modifier = Modifier.size(40.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SavedContent(
    state: SavedUiState,
    onRefresh: () -> Unit,
    onCategory: (String?) -> Unit,
    onVenue: (Int) -> Unit,
    onRemove: (VenueCard) -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        if (state.items.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                EmptyState(
                    icon = Icons.Outlined.BookmarkBorder,
                    title = stringResource(R.string.saved_empty_title),
                    subtitle = stringResource(R.string.saved_empty_text),
                    modifier = Modifier.padding(top = 48.dp),
                )
            }
            return@PullToRefreshBox
        }
        val allLabel = stringResource(R.string.saved_chip, stringResource(R.string.saved_all), state.items.size)
        val chips = buildList {
            add(ChipItem(ALL, allLabel))
            state.categories.forEach { c ->
                add(ChipItem(c.slug, stringResource(R.string.saved_chip, c.name, c.count)))
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "chips") {
                FilterChipRow(
                    items = chips,
                    selectedKeys = setOf(state.category ?: ALL),
                    onClick = { onCategory(it.key.takeIf { k -> k != ALL }) },
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            val visible = state.visibleItems
            if (visible.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.saved_empty_filter),
                        style = YonimdaText.Body,
                        color = YonimdaColors.Text2,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                    )
                }
            }
            items(visible, key = { it.id }) { venue ->
                VenueCardItem(
                    card = venue.toUi(isFavorite = true),
                    onClick = { onVenue(venue.id) },
                    onToggleFavorite = { onRemove(venue) },
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .animateItem(),
                )
            }
            item(key = "bottom") { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun GuestState(onLogin: () -> Unit) {
    EmptyState(
        icon = Icons.Outlined.BookmarkBorder,
        title = stringResource(R.string.saved_guest_title),
        subtitle = stringResource(R.string.saved_guest_text),
        actionLabel = stringResource(R.string.saved_login),
        onAction = onLogin,
    )
}
