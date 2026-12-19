package com.shuuchuu.app.platform.overlay

import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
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
import com.shuuchuu.app.core.permission.PermissionIntents
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.oslogic.OverlayDecision
import com.shuuchuu.app.domain.session.PhaseAlarmPolicy
import com.shuuchuu.app.domain.session.SessionSnapshot
import com.shuuchuu.app.domain.session.TimerFormat
import com.shuuchuu.app.platform.service.SessionDiagnostics
import com.shuuchuu.app.ui.lock.LockOverlayScreen
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

private val OverlayDecision.isIsland: Boolean
    get() = this == OverlayDecision.SHOW_ISLAND_PILL ||
        this == OverlayDecision.SHOW_ISLAND_EXPANDED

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
        // LifecycleRegistry wajib main thread; kegagalan disposal tidak
        // boleh membunuh proses (crash POCO 1.0.6).
        runCatching {
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        }.onFailure { Log.w("OverlayOwners", "Destroy lifecycle gagal", it) }
        runCatching { viewModelStore.clear() }
            .onFailure { Log.w("OverlayOwners", "Clear ViewModelStore gagal", it) }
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

    /** Keputusan aktif; pill->expanded memakai window yang sama agar
     *  animasi membesar spring benar-benar terlihat. */
    val decisionFlow = MutableStateFlow(OverlayDecision.HIDE)

    /** Jam bangun untuk microcopy Prepare Sleep di overlay. */
    @Volatile
    var flipRequired: Boolean = false

    @Volatile
    var wakeHour: Int = 6

    @Volatile
    var wakeMinute: Int = 0

    /** Callback Emergency Exit valid dari overlay. */
    @Volatile
    var onEmergencyExit: (() -> Unit)? = null

    @Volatile
    var onConfirmTransition: (() -> Unit)? = null

    @Volatile
    var onChooseOvertime: (() -> Unit)? = null

    @Volatile
    var onChooseRest: (() -> Unit)? = null

    private var composeView: ComposeView? = null
    private var owners: OverlayOwners? = null
    private var currentDecision: OverlayDecision = OverlayDecision.HIDE

    val isShowing: Boolean get() = composeView != null

    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * Semua operasi WindowManager/ComposeView/Lifecycle WAJIB main
     * thread. Service men-tick dari Dispatchers.Default; memanggil
     * addView/removeView/LifecycleRegistry dari sana adalah kandidat
     * crash terkuat 1.0.6 (pill tampil, lalu proses mati). Panggilan
     * dari thread lain diteruskan ke main, bukan dieksekusi langsung.
     */
    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching(block).onFailure { error ->
                SessionDiagnostics.islandResult =
                    "gagal: ${error.javaClass.simpleName}: ${error.message}"
                SessionDiagnostics.touch()
                Log.e(TAG, "Operasi overlay gagal (degradasi)", error)
            }
        } else {
            mainHandler.post { onMain(block) }
        }
    }

    /** Terapkan keputusan overlay; aman dipanggil berulang tiap poll. */
    fun apply(decision: OverlayDecision) = onMain { applyOnMain(decision) }

    private fun applyOnMain(decision: OverlayDecision) {
        if (decision == OverlayDecision.HIDE) {
            hideOnMain("keputusan HIDE")
            return
        }
        if (!permissionChecker.canDrawOverlays()) {
            // Izin dicabut/belum diberikan: degradasi ke in-app saja.
            hideOnMain("izin overlay tidak ada")
            return
        }
        if (composeView != null && currentDecision == decision &&
            composeView?.isAttachedToWindow == true
        ) {
            return
        }
        if (composeView != null && currentDecision == decision) {
            // Window dilepas sistem/OEM diam-diam: pasang ulang.
            Log.w(TAG, "Overlay terlepas dari window; memasang ulang")
            hideOnMain("window dilepas sistem/OEM")
        }
        val islandToIsland = composeView != null &&
            currentDecision.isIsland && decision.isIsland
        if (islandToIsland) {
            currentDecision = decision
            decisionFlow.value = decision
            // Pill sejajar status bar/cutout; expanded turun ke bawah
            // status bar agar tombol confirm tidak tertutup kamera.
            composeView?.let { view ->
                runCatching {
                    windowManager?.updateViewLayout(view, islandParams(decision))
                }.onFailure {
                    Log.w(TAG, "Update layout island gagal", it)
                }
            }
            return
        }
        hideOnMain("ganti keputusan ke $decision")
        show(decision)
    }

    fun hide(reason: String = "diminta") = onMain { hideOnMain(reason) }

    private fun hideOnMain(reason: String) {
        val view = composeView ?: return
        SessionDiagnostics.islandRemovals++
        SessionDiagnostics.lastIslandRemovalReason = reason
        SessionDiagnostics.touch()
        runCatching { windowManager?.removeView(view) }
            .onFailure { Log.w(TAG, "Melepas overlay gagal", it) }
        owners?.destroy()
        owners = null
        composeView = null
        currentDecision = OverlayDecision.HIDE
        decisionFlow.value = OverlayDecision.HIDE
    }

    private fun show(decision: OverlayDecision) {
        val manager = windowManager ?: run {
            SessionDiagnostics.islandResult = "gagal: WindowManager null"
            SessionDiagnostics.touch()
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
                    val liveDecision by decisionFlow.collectAsState()
                    // IME insets modern: konten (dialog kode darurat)
                    // terangkat di atas keyboard tanpa
                    // SOFT_INPUT_ADJUST_RESIZE yang deprecated.
                    val island = liveDecision == OverlayDecision.SHOW_ISLAND_PILL ||
                        liveDecision == OverlayDecision.SHOW_ISLAND_EXPANDED
                    Box(
                        if (island) {
                            Modifier.wrapContentHeight()
                        } else {
                            Modifier.fillMaxSize().imePadding()
                        },
                    ) {
                    when (liveDecision) {
                        OverlayDecision.SHOW_ISLAND_PILL,
                        OverlayDecision.SHOW_ISLAND_EXPANDED,
                        -> snapshot?.let { snap ->
                            DynamicIslandContent(
                                snapshot = snap,
                                expanded =
                                    liveDecision ==
                                        OverlayDecision.SHOW_ISLAND_EXPANDED,
                                onTapPill = { openMainActivity() },
                                onConfirm = {
                                    onConfirmTransition?.invoke()
                                },
                                onOvertime = { onChooseOvertime?.invoke() },
                                onRest = { onChooseRest?.invoke() },
                                onOpenFocus = { openFocusModeSettings() },
                            )
                        }

                        OverlayDecision.SHOW_LOCK -> snapshot?.let { snap ->
                            LockOverlayScreen(
                                snapshot = snap,
                                wakeHour = wakeHour,
                                wakeMinute = wakeMinute,
                                onEmergencyExit = { onEmergencyExit?.invoke() },
                                onConfirmTransition = {
                                    onConfirmTransition?.invoke()
                                },
                                flipRequired = flipRequired,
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
        val island = decision == OverlayDecision.SHOW_ISLAND_PILL ||
            decision == OverlayDecision.SHOW_ISLAND_EXPANDED
        val params = if (island) {
            islandParams(decision)
        } else {
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                // Tanpa FLAG_KEEP_SCREEN_ON (hemat daya, Dok. 04) dan
                // tanpa FLAG_NOT_FOCUSABLE supaya keyboard kode
                // darurat bisa naik.
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    @Suppress("DEPRECATION")
                    softInputMode =
                        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                }
            }
        }
        runCatching {
            manager.addView(view, params)
            Log.i(
                TAG,
                "Overlay tampil decision=$decision y=${params.y} " +
                    "w=${params.width} h=${params.height}",
            )
            SessionDiagnostics.islandInstalls++
            SessionDiagnostics.islandResult =
                "terpasang decision=$decision y=${params.y}"
            SessionDiagnostics.touch()
            overlayOwners.resume()
            composeView = view
            owners = overlayOwners
            currentDecision = decision
            decisionFlow.value = decision
        }.onFailure { error ->
            SessionDiagnostics.islandResult =
                "gagal: ${error.javaClass.simpleName}: ${error.message}"
            SessionDiagnostics.touch()
            Log.w(TAG, "Menampilkan overlay gagal (izin dicabut?)", error)
            overlayOwners.destroy()
            composeView = null
            owners = null
            currentDecision = OverlayDecision.HIDE
            decisionFlow.value = OverlayDecision.HIDE
        }
    }

    /**
     * Parameter island: pill ringkas sejajar status bar/cutout kamera
     * (gravity top-center, layout no limits + cutout always), kartu
     * expanded di bawah status bar. Lebar wrap-content agar sentuhan
     * di samping pill diteruskan ke aplikasi lain.
     */
    private fun islandParams(
        decision: OverlayDecision,
    ): WindowManager.LayoutParams {
        val density = context.resources.displayMetrics.density
        val statusBarPx = statusBarHeightPx()
        val expanded = decision == OverlayDecision.SHOW_ISLAND_EXPANDED
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        return WindowManager.LayoutParams(
            if (expanded) {
                minOf(
                    (360 * density).toInt(),
                    context.resources.displayMetrics.widthPixels -
                        (32 * density).toInt(),
                )
            } else {
                WindowManager.LayoutParams.WRAP_CONTENT
            },
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            // Pill tepat di bawah status bar: geometri cutout POCO
            // tidak terbukti dan pill di dalam status bar terbukti
            // tidak terlihat user (1.0.4). Di bawah status bar pill
            // pasti terlihat di semua OEM.
            y = statusBarPx + (8 * density).toInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams
                        .LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams
                        .LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun statusBarHeightPx(): Int {
        val id = context.resources.getIdentifier(
            "status_bar_height",
            "dimen",
            "android",
        )
        return if (id > 0) {
            context.resources.getDimensionPixelSize(id)
        } else {
            (24 * context.resources.displayMetrics.density).toInt()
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

    private fun openFocusModeSettings() {
        for (intent in PermissionIntents.focusModeSettingsIntents(context)) {
            val resolved = runCatching {
                context.packageManager.resolveActivity(intent, 0) != null
            }.getOrDefault(false)
            if (!resolved) continue
            val opened = runCatching {
                context.startActivity(
                    Intent(intent).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    },
                )
            }.onFailure {
                Log.w(TAG, "Membuka Focus Mode dari island gagal", it)
            }.isSuccess
            if (opened) return
        }
        Log.w(TAG, "Tidak ada layar Focus Mode yang bisa dibuka")
    }

    private companion object {
        const val TAG = "OverlayWindowManager"
    }
}

/**
 * Dynamic Island Shuuchuu (overlay sendiri, bukan fitur OS): pill
 * fase+sisa waktu selama sesi di aplikasi lain, membesar dengan
 * spring menjadi kartu confirm saat transisi menunggu. Ini jaminan
 * floating yang tidak bergantung heads-up OEM.
 */
@Composable
private fun DynamicIslandContent(
    snapshot: SessionSnapshot,
    expanded: Boolean,
    onTapPill: () -> Unit,
    onConfirm: () -> Unit,
    onOvertime: () -> Unit,
    onRest: () -> Unit,
    onOpenFocus: () -> Unit,
) {
    val mode = snapshot.state.mode
    val dot = when (mode) {
        ShuuchuuMode.FOCUS -> ShuuchuuPalette.ToriiVermilion
        ShuuchuuMode.REWARD -> ShuuchuuPalette.KinDark
        ShuuchuuMode.OFFLINE_REST -> ShuuchuuPalette.BambooDark
        ShuuchuuMode.COOLDOWN -> ShuuchuuPalette.IndigoDark
        else -> ShuuchuuPalette.ShuIroSoft
    }
    val phaseLabel = when (mode) {
        ShuuchuuMode.FOCUS -> "Fokus"
        ShuuchuuMode.OFFLINE_REST -> "Istirahat"
        ShuuchuuMode.REWARD -> "Reward"
        ShuuchuuMode.COOLDOWN -> "Transisi"
        ShuuchuuMode.PREPARE_SLEEP -> "Tidur"
        ShuuchuuMode.STANDBY -> "Siaga"
    }
    val timeText = when {
        snapshot.overtimeSec > 0 ->
            TimerFormat.formatOvertimeSec(snapshot.overtimeSec)
        snapshot.awaitingConfirm || snapshot.awaitingFocusDecision -> "00:00"
        else -> TimerFormat.formatRemainingMs(snapshot.remainingMs)
    }
    Box(contentAlignment = Alignment.TopCenter) {
        Surface(
            modifier = Modifier
                .padding(horizontal = if (expanded) 16.dp else 0.dp)
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = 0.72f,
                        stiffness = 260f,
                    ),
                )
                .then(
                    if (expanded) {
                        Modifier
                    } else {
                        Modifier.clickable { onTapPill() }
                    },
                ),
            shape = RoundedCornerShape(if (expanded) 28.dp else 999.dp),
            color = ShuuchuuPalette.SumiBg,
            border = BorderStroke(1.5.dp, dot),
            contentColor = ShuuchuuPalette.WashiText,
            shadowElevation = 10.dp,
        ) {
            if (!expanded) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = 12.dp,
                        vertical = 6.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(dot),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "$phaseLabel $timeText",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = ShuuchuuPalette.WashiText,
                    )
                }
            } else {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(dot),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = when {
                                snapshot.awaitingFocusDecision ->
                                    "Fokus selesai"
                                snapshot.awaitingRewardGate ->
                                    "Matikan Focus Mode dulu"
                                else -> "$phaseLabel selesai"
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    Text(
                        text = when {
                            snapshot.awaitingFocusDecision ->
                                "Oke, masuk Istirahat No HP — atau " +
                                    "lanjut Overtime?"
                            snapshot.awaitingRewardGate ->
                                "Reward belum mulai. Matikan Focus " +
                                    "Mode OS, lalu confirm."
                            snapshot.pendingTransitionTo != null ->
                                "Tekan confirm untuk pindah sesi. " +
                                    "Sudah menunggu " +
                                    "${snapshot.confirmWaitSec} detik."
                            else -> "Menunggu confirm untuk pindah sesi."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = ShuuchuuPalette.SumiOnSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(10.dp),
                    ) {
                        when {
                            snapshot.awaitingFocusDecision -> {
                                Button(onClick = onRest) {
                                    Text("Oke, Istirahat")
                                }
                                OutlinedButton(onClick = onOvertime) {
                                    Text("Overtime")
                                }
                            }
                            snapshot.awaitingRewardGate -> {
                                Button(onClick = onOpenFocus) {
                                    Text("Buka Focus Mode OS")
                                }
                                OutlinedButton(onClick = onConfirm) {
                                    Text(
                                        PhaseAlarmPolicy.confirmLabel(
                                            ShuuchuuMode.REWARD,
                                        ),
                                    )
                                }
                            }
                            else -> Button(onClick = onConfirm) {
                                Text(
                                    snapshot.pendingTransitionTo?.let {
                                        PhaseAlarmPolicy.confirmLabel(it)
                                    } ?: "Oke",
                                )
                            }
                        }
                    }
                }
            }
        }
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
