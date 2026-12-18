package com.shuuchuu.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.shuuchuu.app.core.designsystem.ShuuchuuTheme
import com.shuuchuu.app.ui.home.StandbyPlaceholderScreen
import dagger.hilt.android.AndroidEntryPoint

/**
 * Activity tunggal. Di M0/M1 isinya layar standby placeholder untuk
 * membuktikan tema + design system ter-compile dan tampil; navigasi,
 * onboarding, dan sesi aktif adalah milestone M2.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ShuuchuuTheme {
                StandbyPlaceholderScreen()
            }
        }
    }
}
