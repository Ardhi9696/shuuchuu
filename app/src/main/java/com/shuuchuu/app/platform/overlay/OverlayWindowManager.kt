package com.shuuchuu.app.platform.overlay

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.util.Log
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.shuuchuu.app.MainActivity
import com.shuuchuu.app.core.designsystem.ShuuchuuPalette
import com.shuuchuu.app.core.designsystem.ShuuchuuSpacing
import com.shuuchuu.app.core.designsystem.ShuuchuuTheme
import com.shuuchuu.app.core.permission.PermissionChecker
import com.shuuchuu.app.domain.oslogic.OverlayDecision
import com.shuuchuu.app.domain.session.SessionSnapshot
import com.shuuchuu.app.domain.session.TimerFormat
import com.shuuchuu.app.ui.lock.LockOverlayScreen
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

/** Pemilik lifecycle minimal untuk ComposeView di window overlay. */
private class OverlayOwners : LifecycleOwner, ViewModelStoreOwner,
    SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore = ViewModelStore()
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    fun create() {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
    }

    fun resume() {
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}

/**
 * Pengelola window overlay lintas aplikasi (M3): TYPE_APPLICATION_OVERLAY
 * layar penuh #000000, TANPA FLAG_KEEP_SCREEN_ON supaya screen timeout
 * sistem tetap berjalan (Dok. 04 §4.4.2). Konten memakai ulang
 * [LockOverlayScreen] M2 untuk mode kunci (Emergency Exit tetap
 * berfungsi dari overlay) dan layar intersep untuk FOCUS.
 *
 * Semua operasi idempoten dan aman saat izin dicabut di tengah sesi:
 * kegagalan addView dicatat dan overlay dianggap tidak tampil
 * (graceful degradation BR-29), timer tetap berjalan.
 */
@Singleton
class OverlayWindowManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val permissionChecker: PermissionChecker,
) {
    private val windowManager: WindowManager?
        get() = context.getSystemService(WindowManager::class.java)

    /** Snapshot sesi untuk konten overlay; di-update service tiap tick. */
    val snapshotFlow = MutableStateFlow<SessionSnapshot?>(null)

    /** Jam bangun untuk microcopy Prepare Sleep di overlay. */
    @Volatile
    var wakeHour: Int = 6

    @Volatile
    var wakeMinute: Int = 0

    /** Callback Emergency Exit valid dari overlay. */
    @Volatile
    var onEmergencyExit: (() -> Unit)? = null

    @Volatile
    var onConfirmTransition: (() -> Unit)? = null

    private var composeView: ComposeView? = null
    private var owners: OverlayOwners? = null
    private var currentDecision: OverlayDecision = OverlayDecision.HIDE

    val isShowing: Boolean get() = composeView != null

    /** Terapkan keputusan overlay; aman dipanggil berulang tiap poll. */
    fun apply(decision: OverlayDecision) {
        if (decision == OverlayDecision.HIDE) {
            hide()
            return
        }
        if (!permissionChecker.canDrawOverlays()) {
            // Izin dicabut/belum diberikan: degradasi ke in-app saja.
            hide()
            return
        }
        if (composeView != null && currentDecision == decision) return
        hide()
        show(decision)
    }

    fun hide() {
        val view = composeView ?: return
        runCatching { windowManager?.removeView(view) }
            .onFailure { Log.w(TAG, "Melepas overlay gagal", it) }
        owners?.destroy()
        owners = null
        composeView = null
        currentDecision = OverlayDecision.HIDE
    }

    private fun show(decision: OverlayDecision) {
        val manager = windowManager ?: run {
            Log.w(TAG, "WindowManager tidak tersedia; overlay tidak tampil")
            return
        }
        val overlayOwners = OverlayOwners().apply { create() }
        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(overlayOwners)
            setViewTreeViewModelStoreOwner(overlayOwners)
            setViewTreeSavedStateRegistryOwner(overlayOwners)
            setContent {
                ShuuchuuTheme(darkTheme = true) {
                    val snapshot by snapshotFlow.collectAsState()
                    // IME insets modern: konten (dialog kode darurat)
                    // terangkat di atas keyboard tanpa
                    // SOFT_INPUT_ADJUST_RESIZE yang deprecated.
                    Box(Modifier.fillMaxSize().imePadding()) {
                    when (decision) {
                        OverlayDecision.SHOW_LOCK -> snapshot?.let { snap ->
                            LockOverlayScreen(
                                snapshot = snap,
                                wakeHour = wakeHour,
                                wakeMinute = wakeMinute,
                                onEmergencyExit = { onEmergencyExit?.invoke() },
                                onConfirmTransition = {
                                    onConfirmTransition?.invoke()
                                },
                            )
                        } ?: LockPlaceholder()
                        OverlayDecision.SHOW_FOCUS_INTERCEPT ->
                            FocusInterceptContent(
                                snapshot = snapshot,
                                onReturnToShuuchuu = { openMainActivity() },
                            )
                        OverlayDecision.HIDE -> Unit
                    }
                    }
                }
            }
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            // Tanpa FLAG_KEEP_SCREEN_ON (hemat daya, Dok. 04) dan tanpa
            // FLAG_NOT_FOCUSABLE supaya keyboard kode darurat bisa naik.
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                // API 26-29 belum punya IME insets yang andal untuk
                // window overlay; adjust-resize lama dipertahankan
                // hanya di sana. API 30+ memakai imePadding() di atas.
                @Suppress("DEPRECATION")
                softInputMode =
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            }
        }
        runCatching {
            manager.addView(view, params)
            overlayOwners.resume()
            composeView = view
            owners = overlayOwners
            currentDecision = decision
        }.onFailure { error ->
            Log.w(TAG, "Menampilkan overlay gagal (izin dicabut?)", error)
            overlayOwners.destroy()
            composeView = null
            owners = null
            currentDecision = OverlayDecision.HIDE
        }
    }

    private fun openMainActivity() {
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
            )
        }.onFailure { Log.w(TAG, "Membuka Shuuchuu dari overlay gagal", it) }
    }

    private companion object {
        const val TAG = "OverlayWindowManager"
    }
}

@Composable
private fun LockPlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ShuuchuuPalette.OledBlack),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "集中",
            style = MaterialTheme.typography.displayMedium,
            color = ShuuchuuPalette.LockTextMuted,
        )
    }
}

/** Intersep FOCUS: aplikasi terlarang dijeda selama sesi (Dok. 05). */
@Composable
private fun FocusInterceptContent(
    snapshot: SessionSnapshot?,
    onReturnToShuuchuu: () -> Unit,
) {
    val remaining = snapshot?.let {
        TimerFormat.formatRemainingMs(it.remainingMs)
    } ?: "--:--"
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ShuuchuuPalette.OledBlack),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(ShuuchuuSpacing.screenGutter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.lg),
        ) {
            Text(
                text = "集中",
                style = MaterialTheme.typography.displayMedium,
                color = ShuuchuuPalette.LockTextMuted,
            )
            Text(
                text = "Aplikasi ini dijeda selama sesi Fokus.",
                style = MaterialTheme.typography.titleMedium,
                color = ShuuchuuPalette.LockTextPrimary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Waktu tersisa: $remaining. Tetap biarkan Focus " +
                    "Mode aktif sampai waktu Reward dimulai.",
                style = MaterialTheme.typography.bodyMedium,
                color = ShuuchuuPalette.LockTextMuted,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onReturnToShuuchuu) {
                Text("Kembali ke Shuuchuu")
            }
        }
    }
}
