package com.nauka.yonimda.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nauka.yonimda.R
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme

/**
 * Clickable fake search field (Home header): 52dp white rounded box with a search icon and a
 * grey hint ("Masalan: tushlik 20 000 soʻmgacha"). Opens the search screen.
 */
@Composable
fun SearchFieldButton(
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.ui_search)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = YonimdaColors.Text3, modifier = Modifier.size(20.dp))
        Text(placeholder, style = YonimdaText.Input, color = YonimdaColors.Text3, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Real search input (Qidiruv): 48dp, 2dp primary border, primary search icon, clear button.
 * @param onSearch called on the keyboard "search" action.
 */
@Composable
fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.ui_search_hint),
    onSearch: (() -> Unit)? = null,
    autoFocus: Boolean = false,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val label = stringResource(R.string.ui_search)
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(YonimdaShape.Large)
            .background(YonimdaColors.Surface)
            .border(2.dp, YonimdaColors.Primary, YonimdaShape.Large)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = YonimdaColors.Primary, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(placeholder, style = YonimdaText.Input, color = YonimdaColors.Text3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = YonimdaText.Input.copy(fontWeight = FontWeight.SemiBold, color = YonimdaColors.Ink),
                cursorBrush = SolidColor(YonimdaColors.Primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onSearch?.invoke() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .semantics { contentDescription = label },
            )
        }
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQueryChange("") }) {
                Icon(
                    Icons.Outlined.Cancel,
                    contentDescription = stringResource(R.string.ui_clear),
                    tint = YonimdaColors.Text3,
                    modifier = Modifier.size(20.dp),
                )
            }
        } else {
            Box(Modifier.size(12.dp))
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF1552D9, widthDp = 390)
@Composable
private fun InputsPreview() {
    YonimdaTheme {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SearchFieldButton("Masalan: tushlik 20 000 soʻmgacha", onClick = {})
            SearchField("kaf", onQueryChange = {})
            SearchField("", onQueryChange = {})
        }
    }
}

