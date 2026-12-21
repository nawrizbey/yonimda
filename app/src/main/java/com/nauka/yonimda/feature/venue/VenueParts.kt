package com.nauka.yonimda.feature.venue

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.nauka.yonimda.ui.components.CategoryChip
import com.nauka.yonimda.ui.components.ErrorState
import com.nauka.yonimda.ui.components.LoadingState
import com.nauka.yonimda.ui.components.apiErrorText
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaText

/** "🕓 Menyu yangilandi: 2 kun oldin" line (server text). */
@Composable
internal fun UpdatedLine(text: String?, modifier: Modifier = Modifier) {
    if (text.isNullOrBlank()) return
    Row(
        modifier.padding(horizontal = 20.dp).padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(Icons.Outlined.Update, contentDescription = null, tint = YonimdaColors.Text2, modifier = Modifier.size(14.dp))
        Text(text, style = YonimdaText.Caption, color = YonimdaColors.Text2)
    }
}

/** Sticky horizontally scrolling chip row (menu sections, dates, course sections). */
@Composable
internal fun StickyChips(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    background: Color = YonimdaColors.Surface2,
) {
    val rowState = rememberLazyListState()
    LaunchedEffect(selected) {
        if (selected in labels.indices) {
            val visible = rowState.layoutInfo.visibleItemsInfo
            val fully = visible.any { it.index == selected && it.offset >= 0 && it.offset + it.size <= rowState.layoutInfo.viewportEndOffset }
            if (!fully) rowState.animateScrollToItem(selected)
        }
    }
    Box(Modifier.fillMaxWidth().background(background)) {
        LazyRow(
            state = rowState,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(labels) { i, label ->
                CategoryChip(text = label, selected = i == selected, onClick = { onSelect(i) })
            }
        }
    }
}

/** Loading / error block used inside a tab body. */
@Composable
internal fun TabLoading() = LoadingState(Modifier.heightIn(min = 240.dp))

@Composable
internal fun TabError(code: String, onRetry: () -> Unit) {
    ErrorState(
        message = apiErrorText(code),
        onRetry = onRetry,
        isNetwork = code == "network",
        modifier = Modifier.heightIn(min = 240.dp),
    )
}

/** "11:00-16:00" → "11:00–16:00" like the designs. */
internal fun prettyRange(s: String): String = s.replace(Regex("(\\d)\\s*-\\s*(\\d)"), "$1–$2")

/** Form field styled like the designs (12dp radius, border → primary on focus). */
@Composable
internal fun VenueTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    error: String? = null,
    minLines: Int = 1,
    singleLine: Boolean = minLines == 1,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    enabled: Boolean = true,
) {
    androidx.compose.material3.OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        minLines = minLines,
        singleLine = singleLine,
        enabled = enabled,
        keyboardOptions = keyboardOptions,
        textStyle = YonimdaText.Input,
        shape = com.nauka.yonimda.ui.theme.YonimdaShape.Medium,
        colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
            focusedBorderColor = YonimdaColors.Primary,
            unfocusedBorderColor = YonimdaColors.Border,
            focusedLabelColor = YonimdaColors.Primary,
            unfocusedLabelColor = YonimdaColors.Text3,
            cursorColor = YonimdaColors.Primary,
            focusedContainerColor = YonimdaColors.Surface,
            unfocusedContainerColor = YonimdaColors.Surface,
        ),
    )
}

/** Bottom-sheet title row. */
@Composable
internal fun SheetTitle(text: String) {
    Text(
        text,
        style = YonimdaText.SectionTitle,
        color = YonimdaColors.Ink,
        modifier = Modifier.padding(bottom = 12.dp).semantics { heading() },
    )
}
