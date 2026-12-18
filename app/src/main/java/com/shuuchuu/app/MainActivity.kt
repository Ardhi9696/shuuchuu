package com.shuuchuu.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.shuuchuu.app.core.designsystem.ShuuchuuTheme
import com.shuuchuu.app.domain.model.ThemeMode
import com.shuuchuu.app.ui.ShuuchuuApp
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
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsState()
            val darkTheme = when (state.preferences.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            ShuuchuuTheme(darkTheme = darkTheme) {
                ShuuchuuApp(viewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Status izin bisa berubah di Settings OS; sesi bisa berpindah
        // fase di latar belakang oleh monitor service.
        viewModel.onResume()
    }
}
