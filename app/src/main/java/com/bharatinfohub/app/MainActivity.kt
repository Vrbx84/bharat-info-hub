package com.bharatinfohub.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bharatinfohub.app.ui.MainViewModel
import com.bharatinfohub.app.ui.localizedResContext
import com.bharatinfohub.app.ui.screens.MasterSearchScreen
import com.bharatinfohub.app.ui.theme.BharatGlassTheme
import com.bharatinfohub.app.ui.theme.resolveDarkTheme

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels { MainViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val darkTheme = resolveDarkTheme(state.themeMode)
            val resContext = remember(state.isHindi) { localizedResContext(this, state.isHindi) }

            LaunchedEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle
                )
            }

            BharatGlassTheme(
                darkTheme = darkTheme,
                localizedContext = resContext
            ) {
                MasterSearchScreen(state = state, viewModel = viewModel)
            }
        }
    }
}
