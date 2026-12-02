package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.navigation.SabAppRoot
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.SabElectroplatersTheme
import com.example.ui.theme.isResolvedDarkTheme
import com.example.ui.viewmodel.DirectoryViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            val directoryViewModel: DirectoryViewModel = viewModel()
            val uiState by directoryViewModel.uiState.collectAsStateWithLifecycle()
            val useDarkBars = isResolvedDarkTheme(uiState.themeMode)

            LaunchedEffect(useDarkBars) {
                if (useDarkBars) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    )
                }
            }

            var showSplash by rememberSaveable { mutableStateOf(true) }

            SabElectroplatersTheme(themeMode = uiState.themeMode) {
                Crossfade(
                    targetState = showSplash,
                    animationSpec = tween(durationMillis = 220),
                    label = "splash_to_app"
                ) { isSplash ->
                    if (isSplash) {
                        SplashScreen(onFinished = { showSplash = false })
                    } else {
                        SabAppRoot(viewModel = directoryViewModel)
                    }
                }
            }
        }
    }
}
