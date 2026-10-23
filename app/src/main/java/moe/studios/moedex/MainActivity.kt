package moe.studios.moedex

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.studios.moedex.data.AppSettings
import moe.studios.moedex.data.ThemeMode
import moe.studios.moedex.ui.navigation.MoedexNavHost
import moe.studios.moedex.ui.theme.MoedexTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        val container = (application as MoedexApp).container
        // Hold the splash until settings and sites are read, so the first frame is the right one.
        splash.setKeepOnScreenCondition {
            container.settings.settings.value == null || container.sites.state.value == null
        }
        enableEdgeToEdge()

        setContent {
            val stored by container.settings.settings.collectAsStateWithLifecycle()
            val settings = stored ?: AppSettings()
            val dark = when (settings.themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            // System bar icons follow the app's theme, which may differ from the system's.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LightScrim, DarkScrim) { dark },
                )
                onDispose {}
            }
            MoedexTheme(themeMode = settings.themeMode, dynamicColor = settings.dynamicColor) {
                MoedexNavHost()
            }
        }
    }

    private companion object {
        val LightScrim = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DarkScrim = Color.argb(0x80, 0x1b, 0x1b, 0x25)
    }
}
