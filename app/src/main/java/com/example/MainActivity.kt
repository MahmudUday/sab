package com.example

import android.graphics.Color
import android.os.Build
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
        enableSafeHighRefreshRate()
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
                    animationSpec = tween(durationMillis = 200),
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

    /**
     * Requests the highest native refresh rate supported by the device's current
     * physical display resolution (e.g. 90Hz, 120Hz, 144Hz), without ever forcing
     * an unsupported display mode or changing screen resolution.
     */
    private fun enableSafeHighRefreshRate() {
        runCatching {
            val activeDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            } ?: return

            val currentMode = activeDisplay.mode ?: return
            val bestMatchingMode = activeDisplay.supportedModes
                .asSequence()
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
                ?: return

            if (bestMatchingMode.modeId != currentMode.modeId) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = bestMatchingMode.modeId
                }
            }
        }
    }
}
