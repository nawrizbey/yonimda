package com.nauka.yonimda.feature.onboarding

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nauka.yonimda.AppLocale
import com.nauka.yonimda.LocalAppContainer
import com.nauka.yonimda.R
import com.nauka.yonimda.ui.theme.Barlow
import com.nauka.yonimda.ui.theme.StatusBarIcons
import com.nauka.yonimda.ui.theme.YonimdaColors
import com.nauka.yonimda.ui.theme.YonimdaShape
import com.nauka.yonimda.ui.theme.YonimdaText
import com.nauka.yonimda.ui.theme.YonimdaTheme
import kotlinx.coroutines.launch

/** Language codes in the order of the design (English · Oʻzbekcha · Русский). */
private val LANGUAGES = listOf(
    "en" to R.string.onboarding_lang_en,
    "uz" to R.string.onboarding_lang_uz,
    "ru" to R.string.onboarding_lang_ru,
)

/**
 * First-run screen (design/Kirish.dc.html): pick the UI language, then sign in with a phone
 * number or continue as a guest.
 *
 * Choosing a language recreates the activity; the selection is read back from [AppLocale],
 * so the screen comes back in the same state with the new language applied.
 */
@Composable
fun OnboardingScreen(onDone: () -> Unit, onLogin: () -> Unit) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentLang = remember { AppLocale.get(context) }
    var leaving by remember { mutableStateOf(false) }

    OnboardingContent(
        selectedLang = currentLang,
        onSelectLang = { code ->
            if (code != currentLang) container.setLanguage(context.findActivity(), code)
        },
        // Onboarding is marked done by the login screen once sign-in succeeds; marking it here
        // would switch the NavHost start destination while the login screen is still needed.
        // Coming back from the login screen therefore shows this screen again.
        onLogin = onLogin,
        onGuest = {
            if (!leaving) {
                leaving = true
                scope.launch {
                    container.session.setOnboardingDone(true)
                    onDone()
                }
            }
        },
    )
}

@Composable
private fun OnboardingContent(
    selectedLang: String,
    onSelectLang: (String) -> Unit,
    onLogin: () -> Unit,
    onGuest: () -> Unit,
) {
    StatusBarIcons(darkIcons = false)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(YonimdaColors.Primary),
    ) {
        // Fill the screen; on short screens keep a usable card height and scroll instead.
        val minHeight = if (maxHeight > 640.dp) maxHeight else 640.dp
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = minHeight),
        ) {
            BrandCard(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
            )
            BottomPanel(selectedLang, onSelectLang, onLogin, onGuest)
        }
    }
}

@Composable
private fun BrandCard(modifier: Modifier = Modifier) {
    Column(
        modifier
            .border(BorderStroke(3.dp, Color.White), RoundedCornerShape(24.dp))
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        val logoCd = stringResource(R.string.onboarding_logo_cd)
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.logo_wordmark_white),
            contentDescription = logoCd,
            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { heading() },
        )
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(R.string.onboarding_tagline),
            style = YonimdaText.Body.copy(fontSize = 18.sp, lineHeight = 26.sp),
            color = YonimdaColors.PrimarySoft2,
        )
    }
}


@Composable
private fun BottomPanel(
    selectedLang: String,
    onSelectLang: (String) -> Unit,
    onLogin: () -> Unit,
    onGuest: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(YonimdaColors.Surface)
            .padding(start = 20.dp, end = 20.dp, top = 24.dp)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(bottom = 32.dp),
    ) {
        Text(
            stringResource(R.string.onboarding_choose_language),
            style = YonimdaText.Overline,
            color = YonimdaColors.Text3,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(10.dp))
        val groupCd = stringResource(R.string.onboarding_language_group_cd)
        Row(
            Modifier
                .fillMaxWidth()
                .selectableGroup()
                .semantics { contentDescription = groupCd },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LANGUAGES.forEach { (code, label) ->
                LanguageOption(
                    label = stringResource(label),
                    selected = code == selectedLang,
                    onClick = { onSelectLang(code) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onLogin,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = YonimdaShape.Large,
            colors = ButtonDefaults.buttonColors(
                containerColor = YonimdaColors.Primary,
                contentColor = Color.White,
            ),
        ) {
            Icon(Icons.Outlined.Phone, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(R.string.onboarding_login),
                style = YonimdaText.Button.copy(fontSize = 17.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onGuest,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = YonimdaShape.Large,
            border = BorderStroke(2.dp, YonimdaColors.Primary),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = YonimdaColors.Surface,
                contentColor = YonimdaColors.Primary,
            ),
        ) {
            Text(
                stringResource(R.string.onboarding_guest),
                style = YonimdaText.Button,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LanguageOption(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .height(48.dp)
            .clip(YonimdaShape.Medium)
            .background(if (selected) YonimdaColors.Primary else YonimdaColors.Surface)
            .border(1.dp, if (selected) YonimdaColors.Primary else YonimdaColors.Border, YonimdaShape.Medium)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = YonimdaText.Body.copy(
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            ),
            color = if (selected) Color.White else YonimdaColors.Ink,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Preview(widthDp = 390, heightDp = 844)
@Composable
private fun OnboardingPreview() {
    YonimdaTheme {
        OnboardingContent(selectedLang = "uz", onSelectLang = {}, onLogin = {}, onGuest = {})
    }
}
