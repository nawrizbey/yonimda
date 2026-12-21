package com.nauka.yonimda.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Keeps track of which status-bar icon style the visible screens want. The most recently
 * entered request wins, so navigation transitions (old + new screen composed together)
 * resolve to the new screen. Default (no requests): dark icons.
 */
class StatusBarController internal constructor() {
    private val requests = mutableStateListOf<Pair<Any, Boolean>>()
    val darkIcons: Boolean get() = requests.lastOrNull()?.second ?: true
    internal fun push(key: Any, dark: Boolean) { requests.add(key to dark) }
    internal fun remove(key: Any) { requests.removeAll { it.first === key } }
}

val LocalStatusBarController = staticCompositionLocalOf<StatusBarController?> { null }

/**
 * Light-only Yonimda theme (Barlow fonts, design tokens, 14/12/10 corner radii).
 * Status-bar and navigation-bar icons are dark by default; a screen with a blue header
 * under the status bar can call [StatusBarIcons] with `darkIcons = false`.
 */
@Composable
fun YonimdaTheme(content: @Composable () -> Unit) {
    val controller = remember { StatusBarController() }
    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(view, controller) {
            snapshotFlow { controller.darkIcons }.collect { dark ->
                val window = view.context.findActivity()?.window ?: return@collect
                val insets = WindowCompat.getInsetsController(window, view)
                insets.isAppearanceLightStatusBars = dark
                insets.isAppearanceLightNavigationBars = true
            }
        }
    }
    CompositionLocalProvider(LocalStatusBarController provides controller) {
        MaterialTheme(
            colorScheme = YonimdaLightColorScheme,
            typography = YonimdaTypography,
            shapes = YonimdaShapes,
            content = content,
        )
    }
}

/**
 * Requests a status-bar icon style while this composable is in the composition.
 * Use `StatusBarIcons(darkIcons = false)` on screens whose blue header sits under the status bar.
 */
@Composable
fun StatusBarIcons(darkIcons: Boolean) {
    val controller = LocalStatusBarController.current ?: return
    DisposableEffect(controller, darkIcons) {
        val key = Any()
        controller.push(key, darkIcons)
        onDispose { controller.remove(key) }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
