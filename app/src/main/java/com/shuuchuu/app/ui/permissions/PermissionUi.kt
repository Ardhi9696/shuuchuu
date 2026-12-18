package com.shuuchuu.app.ui.permissions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import android.util.Log
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.shuuchuu.app.core.designsystem.ShuuchuuSpacing
import com.shuuchuu.app.core.designsystem.shuuchuu
import com.shuuchuu.app.core.permission.PermissionIntents
import com.shuuchuu.app.domain.oslogic.PermissionKind
import com.shuuchuu.app.domain.oslogic.PermissionStatus
import com.shuuchuu.app.domain.oslogic.needsRestrictedSettingsHint

/** Teks prominent disclosure per izin (microcopy Dok. 05 §5.4). */
data class PermissionDisclosure(
    val title: String,
    val description: String,
    val confirmLabel: String,
)

fun disclosureFor(kind: PermissionKind): PermissionDisclosure = when (kind) {
    PermissionKind.USAGE_ACCESS -> PermissionDisclosure(
        title = "Izinkan Akses Penggunaan",
        description = "Shuuchuu menggunakan data aplikasi yang sedang " +
            "terbuka untuk menampilkan layar kunci saat sesi Fokus atau " +
            "Istirahat berlangsung serta menghitung ringkasan screen " +
            "time di tab Statistik. Semua data diproses dan disimpan " +
            "100% di perangkat Anda tanpa dikirim ke mana pun.",
        confirmLabel = "Buka Pengaturan",
    )
    PermissionKind.OVERLAY -> PermissionDisclosure(
        title = "Izinkan Tampil di Atas Aplikasi Lain",
        description = "Izin ini dibutuhkan agar layar hitam tenang dapat " +
            "menahan pembukaan aplikasi terlarang selama mode Fokus, " +
            "Istirahat No HP, Transisi, dan Prepare Tidur. Layar " +
            "panggilan masuk dan alarm tetap selalu bisa diakses.",
        confirmLabel = "Buka Pengaturan",
    )
    PermissionKind.NOTIFICATION_ACCESS -> PermissionDisclosure(
        title = "Izinkan Akses Notifikasi (Hanya Menghitung)",
        description = "Shuuchuu menahan notifikasi yang mengganggu " +
            "selama sesi aktif dan menampilkan jumlahnya saat waktu " +
            "Reward tiba. Aplikasi tidak membaca, menyimpan, atau " +
            "membagikan isi pesan, judul, maupun nama pengirim.",
        confirmLabel = "Buka Pengaturan",
    )
    PermissionKind.POST_NOTIFICATIONS -> PermissionDisclosure(
        title = "Izinkan Notifikasi Shuuchuu",
        description = "Notifikasi dipakai untuk status sesi yang sedang " +
            "berjalan, pengingat Prepare Sleep, dan ringkasan blok " +
            "selesai. Tanpa izin ini timer tetap berjalan, hanya " +
            "pengingatnya yang tidak tampil.",
        confirmLabel = "Izinkan",
    )
    PermissionKind.EXACT_ALARM -> PermissionDisclosure(
        title = "Izinkan Alarm Tepat Waktu",
        description = "Alarm tepat waktu membuat kunci Prepare Sleep, " +
            "pengingat H-15, dan jam bangun berjalan persis pada " +
            "waktunya. Tanpa izin ini Shuuchuu memakai alarm perkiraan " +
            "yang bisa bergeser beberapa menit.",
        confirmLabel = "Buka Pengaturan",
    )
    PermissionKind.DND_ACCESS -> PermissionDisclosure(
        title = "Izinkan Akses Jangan Ganggu",
        description = "Aktifkan Mode Jangan Ganggu opsional agar " +
            "perangkat tetap senyap selama Istirahat No HP, Transisi, " +
            "dan Prepare Tidur. Alarm dan panggilan prioritas Anda " +
            "tetap aman, dan pengaturan DND Anda dipulihkan persis " +
            "setelah sesi selesai.",
        confirmLabel = "Buka Pengaturan",
    )
    PermissionKind.PHONE_STATE -> PermissionDisclosure(
        title = "Izinkan Deteksi Panggilan Masuk",
        description = "Izin opsional ini hanya dipakai untuk memastikan " +
            "layar kunci otomatis menyingkir saat ada telepon masuk. " +
            "Nomor telepon dan riwayat panggilan tidak dibaca.",
        confirmLabel = "Izinkan",
    )
}

fun permissionLabel(kind: PermissionKind): String = when (kind) {
    PermissionKind.USAGE_ACCESS -> "Akses Penggunaan"
    PermissionKind.OVERLAY -> "Tampil di Atas Aplikasi Lain"
    PermissionKind.NOTIFICATION_ACCESS -> "Akses Notifikasi (Hanya Menghitung)"
    PermissionKind.POST_NOTIFICATIONS -> "Notifikasi Shuuchuu"
    PermissionKind.EXACT_ALARM -> "Alarm Tepat Waktu"
    PermissionKind.DND_ACCESS -> "Akses Jangan Ganggu (DND)"
    PermissionKind.PHONE_STATE -> "Deteksi Panggilan Masuk"
}

fun permissionShortDescription(kind: PermissionKind): String = when (kind) {
    PermissionKind.USAGE_ACCESS -> "Deteksi aplikasi aktif untuk layar kunci"
    PermissionKind.OVERLAY -> "Kunci fokus layar penuh lintas aplikasi"
    PermissionKind.NOTIFICATION_ACCESS -> "Tahan interupsi, hanya menghitung"
    PermissionKind.POST_NOTIFICATIONS -> "Status sesi & pengingat tidur"
    PermissionKind.EXACT_ALARM -> "Jadwal Prepare Sleep persis waktu"
    PermissionKind.DND_ACCESS -> "Senyap otomatis saat jeda (opsional)"
    PermissionKind.PHONE_STATE -> "Overlay menyingkir saat telepon (opsional)"
}

/** Panduan gerbang Restricted Setting Android untuk aplikasi sideload. */
const val RESTRICTED_SETTINGS_HINT: String =
    "Jika tombolnya abu-abu (Restricted Setting): buka Pengaturan > " +
        "Aplikasi > Shuuchuu > menu ⋮ > Izinkan pengaturan terbatas, " +
        "lalu kembali ke sini."

/**
 * Teks panduan Restricted Setting + pintasan ke App info Shuuchuu
 * (tempat menu ⋮ berada). Hanya untuk Usage Access & Notification
 * Access; tampilkan bila salah satunya belum aktif.
 */
@Composable
fun RestrictedSettingsHint() {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.xs)) {
        Text(
            text = RESTRICTED_SETTINGS_HINT,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
            onClick = {
                runCatching {
                    context.startActivity(
                        PermissionIntents.appDetailsSettingsIntent(context),
                    )
                }.onFailure { error ->
                    Log.e("PermissionUi", "Membuka App info gagal", error)
                }
            },
            modifier = Modifier.semantics {
                contentDescription = "Buka info aplikasi Shuuchuu"
            },
        ) {
            Text("Buka Info Aplikasi")
        }
    }
}

/**
 * Dialog prominent disclosure: WAJIB tampil sebelum layar pengaturan
 * OS dibuka (BR-12). User selalu bisa menolak dan tetap memakai
 * timer dasar.
 */
@Composable
fun PermissionDisclosureDialog(
    kind: PermissionKind,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val disclosure = disclosureFor(kind)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(disclosure.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.sm)) {
                Text(
                    text = disclosure.description,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (kind.needsRestrictedSettingsHint) {
                    RestrictedSettingsHint()
                }
                Text(
                    text = "Timer dasar tetap berjalan penuh tanpa izin ini.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text(disclosure.confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Nanti Saja") }
        },
    )
}

/** Satu baris status izin dengan tombol aktifkan/periksa. */
@Composable
fun PermissionStatusRow(
    kind: PermissionKind,
    status: PermissionStatus,
    onRequest: (PermissionKind) -> Unit,
) {
    val granted = status.isGranted(kind)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = permissionLabel(kind),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = permissionShortDescription(kind),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (granted) {
            Text(
                text = "✓ Aktif",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.shuuchuu.success,
                modifier = Modifier.semantics {
                    contentDescription = "${permissionLabel(kind)} aktif"
                },
            )
        } else {
            TextButton(
                onClick = { onRequest(kind) },
                modifier = Modifier.semantics {
                    contentDescription = "Aktifkan ${permissionLabel(kind)}"
                },
            ) {
                Text("Aktifkan")
            }
        }
    }
}
