package com.shuuchuu.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.shuuchuu.app.core.designsystem.ShuuchuuTheme
import com.shuuchuu.app.domain.model.ThemeSelectionPolicy
import com.shuuchuu.app.ui.ShuuchuuApp
import com.shuuchuu.app.platform.service.SessionDiagnostics
import com.shuuchuu.app.ui.ShuuchuuViewModel
import dagger.hilt.android.AndroidEntryPoint

/**
 * Activity tunggal. Tema mengikuti preferensi user (Sumi gelap default,
 * Washi terang, atau sistem); seluruh layar dirutekan state-based oleh
 * [ShuuchuuApp] dari mode sesi aktif.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: ShuuchuuViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsState()
            val darkTheme = ThemeSelectionPolicy.resolveDarkTheme(
                mode = state.preferences.themeMode,
                systemInDarkTheme = isSystemInDarkTheme(),
            )
            ShuuchuuTheme(darkTheme = darkTheme) {
                ShuuchuuApp(viewModel)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        SessionDiagnostics.activityForeground = true
        SessionDiagnostics.touch()
    }

    override fun onStop() {
        SessionDiagnostics.activityForeground = false
        SessionDiagnostics.touch()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        SessionDiagnostics.activityForeground = true
        // Status izin bisa berubah di Settings OS; sesi bisa berpindah
        // fase di latar belakang oleh monitor service.
        viewModel.onResume()
    }
}
