package com.rpgengine.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.rpgengine.app.data.local.preferences.ThemeMode
import com.rpgengine.app.ui.navigation.RpgEngineApp
import com.rpgengine.app.ui.theme.RpgEngineTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as RpgEngineApplication).appContainer
        setContent {
            val mode by container.preferences.themeMode.collectAsState(initial = ThemeMode.SYSTEM)
            val darkTheme = when (mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }
            SideEffect {
                val bars = if (darkTheme) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            RpgEngineTheme(darkTheme = darkTheme) {
                RpgEngineApp()
            }
        }
    }
}
