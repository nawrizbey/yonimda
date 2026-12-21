package com.nauka.yonimda

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import coil3.compose.setSingletonImageLoaderFactory
import com.nauka.yonimda.ui.navigation.YonimdaNavHost
import com.nauka.yonimda.ui.theme.YonimdaTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as YonimdaApp).container
        setContent {
            setSingletonImageLoaderFactory { container.imageLoader }
            CompositionLocalProvider(LocalAppContainer provides container) {
                YonimdaTheme {
                    YonimdaNavHost()
                }
            }
        }
    }
}
