package com.shuuchuu.app.ui.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.util.Log
import com.shuuchuu.app.core.permission.PermissionIntents
import com.shuuchuu.app.core.designsystem.ShuuchuuHaptics
import com.shuuchuu.app.core.designsystem.ShuuchuuPalette
import com.shuuchuu.app.platform.service.SessionDiagnostics
import com.shuuchuu.app.core.designsystem.ShuuchuuSpacing
import com.shuuchuu.app.domain.engine.EmergencyCodeGenerator
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.session.EmergencyCodeInput
import com.shuuchuu.app.domain.session.SessionSnapshot
import com.shuuchuu.app.domain.session.TimerFormat
import kotlinx.coroutines.delay

private val REST_MICROCOPY = listOf(
    "Letakkan HP sejenak. Biarkan otak merapikan apa yang baru dipelajari.",
    "Pandang jauh ke objek berjarak beberapa meter selama 20 detik.",
    "Tarik napas pelan, regangkan bahu dan pergelangan tangan.",
    "Minum seteguk air putih tanpa membuka layar.",
    "Tutup mata sebentar. Hadiahmu menunggu setelah jeda ini selesai.",
    "Jeda tanpa layar membantu ingatan menempel lebih kuat.",
    "Lepaskan dulu rasa ingin mengecek pesan. Semuanya masih aman.",
    "Duduk tegak, lemaskan rahang, beri ruang untuk pikiran hening.",
)

/**
 * Layar kunci in-app OLED #000000 untuk OFFLINE_REST, COOLDOWN, dan
 * PREPARE_SLEEP (M2; overlay lintas aplikasi adalah M3).
 *
 * Emergency Exit (BR-16): tahan sudut kanan bawah 5 detik (progress
 * terlihat, lepas sebelum penuh = batal) lalu ketik kode 36 karakter
 * manual; paste ditolak lewat [EmergencyCodeInput.acceptChange].
 */
@Composable
fun LockOverlayScreen(
    snapshot: SessionSnapshot,
    wakeHour: Int,
    wakeMinute: Int,
    onEmergencyExit: () -> Unit,
    onConfirmTransition: () -> Unit = {},
    flipRequired: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val mode = snapshot.state.mode
    var holdProgress by remember { mutableFloatStateOf(0f) }
    var holding by remember { mutableStateOf(false) }
    var emergencyOpenCount by remember { mutableIntStateOf(0) }
    var showEmergency by remember { mutableStateOf(false) }
    val emergencyOpen = holding || showEmergency
    val context = LocalContext.current
    // Getar peringatan flip mati total selama escape dibuka
    // (tahan sudut/dialog/mengetik); service membaca flag ini.
    SideEffect { SessionDiagnostics.emergencyExitOpen = emergencyOpen }
    LaunchedEffect(emergencyOpen) {
        if (emergencyOpen) ShuuchuuHaptics(context).cancel()
    }
    DisposableEffect(Unit) {
        onDispose { SessionDiagnostics.emergencyExitOpen = false }
    }

    LaunchedEffect(holding) {
        if (!holding) {
            holdProgress = 0f
            return@LaunchedEffect
        }
        val startedAt = System.currentTimeMillis()
        while (holding) {
            val elapsed = System.currentTimeMillis() - startedAt
            holdProgress = (elapsed / HOLD_MS.toFloat()).coerceIn(0f, 1f)
            if (elapsed >= HOLD_MS) {
                holding = false
                holdProgress = 0f
                emergencyOpenCount++
                showEmergency = true
                break
            }
            delay(50L)
        }
    }

    val ringColor = when (mode) {
        ShuuchuuMode.OFFLINE_REST -> ShuuchuuPalette.LockRingRest
        ShuuchuuMode.COOLDOWN -> ShuuchuuPalette.LockRingCooldown
        else -> ShuuchuuPalette.LockRingSleep
    }
    val phaseLabel = when (mode) {
        ShuuchuuMode.OFFLINE_REST ->
            "ISTIRAHAT NO HP · Siklus ${snapshot.state.cycleIndex}/${snapshot.state.cyclesPerBlock}"
        ShuuchuuMode.COOLDOWN -> "TRANSISI"
        else -> "PREPARE SLEEP"
    }
    val elapsedMs = (snapshot.plannedPhaseMs - snapshot.remainingMs)
        .coerceAtLeast(0L)
    val microcopy = when {
        snapshot.awaitingRewardGate ->
            "Istirahat selesai. Matikan Focus Mode OS dulu supaya " +
                "Reward bisa mulai — aplikasi reward masih tersuspend. " +
                "Sudah menunggu ${snapshot.confirmWaitSec} detik; " +
                "setelah Focus mati tekan Oke, Mulai Reward."
        snapshot.awaitingConfirm ->
            "Fase selesai. Sudah menunggu ${snapshot.confirmWaitSec} " +
                "detik. Tekan Oke untuk pindah sesi; timer berikutnya " +
                "belum jalan."
        mode == ShuuchuuMode.OFFLINE_REST ->
            REST_MICROCOPY[((elapsedMs / 30_000L) % REST_MICROCOPY.size).toInt()]
        mode == ShuuchuuMode.COOLDOWN ->
            "Turunkan ritme sejenak. Tarik 4 detik · Tahan 4 detik · Hembus 6 detik."
        else ->
            "Waktunya bersiap istirahat. Bangun terjadwal pukul " +
                "%02d:%02d.".format(wakeHour, wakeMinute)
    }
    val progress = if (snapshot.plannedPhaseMs > 0L) {
        (elapsedMs.toFloat() / snapshot.plannedPhaseMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ShuuchuuPalette.OledBlack),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = ShuuchuuSpacing.screenGutter)
                .padding(vertical = ShuuchuuSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.lg),
        ) {
            Spacer(Modifier.height(ShuuchuuSpacing.xxl))
            com.shuuchuu.app.ui.components.TimerRing(
                progress = progress,
                ringColor = ringColor,
                trackColor = ShuuchuuPalette.LockTextMuted.copy(alpha = 0.25f),
                timerText = TimerFormat.formatRemainingMs(snapshot.remainingMs),
                timerTextColor = ShuuchuuPalette.LockTextPrimary,
                label = phaseLabel,
                labelColor = ShuuchuuPalette.LockTextMuted,
            )
            if (flipRequired &&
                (mode == ShuuchuuMode.OFFLINE_REST ||
                    mode == ShuuchuuMode.COOLDOWN) &&
                !snapshot.awaitingConfirm
            ) {
                Text(
                    text = "Balik HP-nya — layar menghadap bawah. " +
                        "Getar berhenti begitu HP telungkup.",
                    style = MaterialTheme.typography.titleMedium,
                    color = ShuuchuuPalette.LockTextPrimary,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                text = microcopy,
                style = MaterialTheme.typography.bodyMedium,
                color = ShuuchuuPalette.LockTextMuted,
                textAlign = TextAlign.Center,
            )
            if (snapshot.awaitingConfirm && !snapshot.awaitingRewardGate) {
                Button(
                    onClick = onConfirmTransition,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text(
                        com.shuuchuu.app.domain.session.PhaseAlarmPolicy
                            .confirmLabel(
                                snapshot.pendingTransitionTo
                                    ?: ShuuchuuMode.STANDBY,
                            ),
                    )
                }
            }
            if (snapshot.awaitingRewardGate) {
                Button(
                    onClick = {
                        for (intent in
                            PermissionIntents.focusModeSettingsIntents(context)) {
                            val launched = runCatching {
                                context.startActivity(intent)
                            }.onFailure { error ->
                                Log.w(
                                    "LockOverlayScreen",
                                    "Intent Focus Mode gagal, coba fallback",
                                    error,
                                )
                            }.isSuccess
                            if (launched) break
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text("Buka Focus Mode OS")
                }
                Button(
                    onClick = onConfirmTransition,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Text("Oke, Mulai Reward")
                }
            }
            if (snapshot.state.blockedNotifCounter > 0) {
                Text(
                    text = "Notifikasi tertahan: ${snapshot.state.blockedNotifCounter}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ShuuchuuPalette.LockTextMuted,
                )
            }
        }

        // Area tahan Emergency Exit: sudut kanan bawah, target >= 48dp.
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .safeDrawingPadding()
                .padding(ShuuchuuSpacing.lg)
                .size(72.dp)
                .semantics {
                    contentDescription =
                        "Tahan 5 detik untuk membuka Emergency Exit"
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = {
                            holding = true
                            try {
                                awaitRelease()
                            } finally {
                                holding = false
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            if (holdProgress > 0f) {
                CircularProgressIndicator(
                    progress = { holdProgress },
                    modifier = Modifier.size(56.dp),
                    color = ShuuchuuPalette.CrimsonDark,
                    trackColor = ShuuchuuPalette.LockTextMuted.copy(alpha = 0.3f),
                )
            }
            Text(
                text = "Tahan",
                style = MaterialTheme.typography.labelSmall,
                color = ShuuchuuPalette.LockTextMuted,
            )
        }
    }

    if (showEmergency) {
        EmergencyExitDialog(
            openCount = emergencyOpenCount,
            onDismiss = { showEmergency = false },
            onConfirm = {
                showEmergency = false
                onEmergencyExit()
            },
        )
    }
}

@Composable
private fun EmergencyExitDialog(
    openCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    // Kode baru tiap dialog dibuka (TC-EE-02).
    val code = remember(openCount) { EmergencyCodeGenerator().generate() }
    var input by remember(openCount) { mutableStateOf("") }
    val correct = EmergencyCodeInput.correctCount(input, code)
    val matches = EmergencyCodeInput.isMatch(input, code)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("⚠ Konfirmasi Keluar Darurat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.md)) {
                Text(
                    text = "Salin kode 36 karakter berikut tanpa spasi " +
                        "secara manual. Paste ditolak; ketik satu per satu.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = EmergencyCodeInput.groupedText(code),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { newValue ->
                        input = EmergencyCodeInput.acceptChange(input, newValue)
                    },
                    label = { Text("Kode darurat") },
                    singleLine = false,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Characters,
                        keyboardType = KeyboardType.Ascii,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription =
                                "Kolom ketik manual kode darurat 36 karakter"
                        },
                )
                Text(
                    text = "Status: $correct/36 benar",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Membuka kunci memotong 50% EXP blok berjalan, " +
                        "tanpa hukuman lain.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = matches,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                Text("⚠ Buka Kunci Darurat")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tetap Lanjutkan")
            }
        },
    )
}

private const val HOLD_MS = 5_000L
