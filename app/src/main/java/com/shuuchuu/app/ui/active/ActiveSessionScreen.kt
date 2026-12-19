package com.shuuchuu.app.ui.active

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shuuchuu.app.core.designsystem.ShuuchuuPalette
import com.shuuchuu.app.core.designsystem.ShuuchuuSpacing
import com.shuuchuu.app.core.designsystem.shuuchuu
import com.shuuchuu.app.domain.engine.TimerEngine
import com.shuuchuu.app.domain.model.ShuuchuuMode
import com.shuuchuu.app.domain.session.SessionSnapshot
import com.shuuchuu.app.domain.session.TimerFormat

/**
 * Layar sesi aktif FOCUS & REWARD (M2).
 * - FOCUS: cincin vermilion, selesai lebih cepat (konfirmasi anti-guilt
 *   bila < 10 menit), pilihan overtime saat 00:00 (cap +30:00).
 * - REWARD: cincin emas Kin, TANPA tombol +5 menit (BR-03); di
 *   00:00 menunggu confirm sebelum masuk Transisi.
 */
@Composable
fun ActiveSessionScreen(
    snapshot: SessionSnapshot,
    onFinishEarly: () -> Unit,
    onChooseOvertime: () -> Unit,
    onChooseRest: () -> Unit = onFinishEarly,
    onConfirmTransition: () -> Unit = onFinishEarly,
    modifier: Modifier = Modifier,
) {
    val mode = snapshot.state.mode
    val isFocus = mode == ShuuchuuMode.FOCUS
    var showCancelDialog by remember { mutableStateOf(false) }

    val elapsedMs = (snapshot.plannedPhaseMs - snapshot.remainingMs)
        .coerceAtLeast(0L)
    val progress = if (snapshot.plannedPhaseMs > 0L) {
        (elapsedMs.toFloat() / snapshot.plannedPhaseMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val overtimeActive = isFocus && snapshot.state.isOvertime &&
        snapshot.remainingMs == 0L
    val timerText = if (overtimeActive || snapshot.awaitingFocusDecision) {
        TimerFormat.formatOvertimeSec(snapshot.overtimeSec)
    } else {
        TimerFormat.formatRemainingMs(snapshot.remainingMs)
    }
    val phaseLabel = when {
        snapshot.awaitingConfirm -> "MENUNGGU CONFIRM"
        snapshot.awaitingFocusDecision -> "FOKUS SELESAI"
        overtimeActive -> "OVERTIME FOKUS"
        isFocus -> "FOKUS · Siklus ${snapshot.state.cycleIndex}/${snapshot.state.cyclesPerBlock}"
        else -> "REWARD · Hadiah"
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = ShuuchuuSpacing.screenGutter)
                .padding(vertical = ShuuchuuSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(0.6f))
            Text(
                text = snapshot.presetName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            com.shuuchuu.app.ui.components.TimerRing(
                progress = if (overtimeActive) 1f else progress,
                ringColor = if (isFocus) {
                    ShuuchuuPalette.ToriiVermilion
                } else {
                    MaterialTheme.colorScheme.tertiary
                },
                trackColor = MaterialTheme.shuuchuu.progressTrack,
                timerText = timerText,
                timerTextColor = MaterialTheme.colorScheme.onBackground,
                label = phaseLabel,
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(ShuuchuuSpacing.xl))
            Text(
                text = when {
                    snapshot.awaitingConfirm ->
                        "Reward selesai. Sudah menunggu " +
                            "${snapshot.confirmWaitSec} detik. Tekan Oke " +
                            "untuk masuk Transisi; timer Transisi belum jalan."
                    snapshot.awaitingFocusDecision ->
                        "Waktu fokus selesai. Oke masuk jeda No HP, atau " +
                            "lanjut overtime? Tidak pindah otomatis."
                    overtimeActive ->
                        "Overtime berjalan, maksimal +30:00 lalu menunggu " +
                            "confirm istirahat. Menit overtime tetap memberi EXP."
                    isFocus -> "Belajar bersih. Jeda No HP menunggu setelah ini."
                    else -> "Nikmati hadiahmu. Saat timer habis, kamu " +
                        "confirm dulu sebelum masuk Transisi."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!isFocus && snapshot.state.blockedNotifCounter > 0) {
                Text(
                    text = "Notifikasi tertahan: ${snapshot.state.blockedNotifCounter}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }

            Spacer(Modifier.weight(1f))

            when {
                snapshot.awaitingConfirm -> {
                    Button(
                        onClick = onConfirmTransition,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(
                            com.shuuchuu.app.domain.session.PhaseAlarmPolicy
                                .confirmLabel(
                                    snapshot.pendingTransitionTo
                                        ?: ShuuchuuMode.COOLDOWN,
                                ),
                        )
                    }
                }
                snapshot.awaitingFocusDecision -> {
                    Button(
                        onClick = onChooseRest,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Oke, Istirahat")
                    }
                    OutlinedButton(
                        onClick = onChooseOvertime,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Overtime")
                    }
                }
                isFocus -> {
                    OutlinedButton(
                        onClick = {
                            val actualSec = elapsedMs / 1_000L +
                                snapshot.overtimeSec
                            if (actualSec < TimerEngine.MIN_FOCUS_SEC_FOR_EXP) {
                                showCancelDialog = true
                            } else {
                                onFinishEarly()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(
                            if (overtimeActive) {
                                "Selesai & Masuk Jeda"
                            } else {
                                "Selesai Lebih Cepat"
                            },
                        )
                    }
                }
                else -> {
                    Button(
                        onClick = onFinishEarly,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text("Selesai & Masuk Transisi")
                    }
                }
            }
        }
    }

    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = { Text("Akhiri sesi sekarang?") },
            text = {
                Text(
                    "Sesi baru berjalan di bawah 10 menit. Jika diakhiri " +
                        "sekarang, sesi tercatat sebagai batal tanpa EXP. " +
                        "Tidak masalah—kamu bisa mulai lagi kapan saja.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCancelDialog = false
                        onFinishEarly()
                    },
                ) {
                    Text("Tetap Batalkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelDialog = false }) {
                    Text("Lanjut Fokus")
                }
            },
        )
    }
}
