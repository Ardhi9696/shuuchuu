package com.shuuchuu.app.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shuuchuu.app.core.designsystem.ShuuchuuSpacing
import com.shuuchuu.app.domain.model.ThemeMode
import com.shuuchuu.app.ui.components.ChoiceChips
import com.shuuchuu.app.ui.components.ShuuchuuCard

/**
 * Onboarding 4 slide (M2): pengenalan siklus, tema + target, cara kerja
 * jeda, dan penjelasan izin opsional. Izin OS TIDAK diminta di sini —
 * penegakan special access adalah M3; tombolnya jujur mengarah ke mode
 * timer dasar dulu.
 */
@Composable
fun OnboardingScreen(
    initialTheme: ThemeMode,
    initialTargetMin: Int,
    onFinish: (ThemeMode, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var page by remember { mutableIntStateOf(0) }
    var theme by remember { mutableStateOf(initialTheme) }
    var target by remember { mutableIntStateOf(initialTargetMin) }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = ShuuchuuSpacing.screenGutter)
                .padding(vertical = ShuuchuuSpacing.xl)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.lg),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "集中 Shuuchuu",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(
                    onClick = { onFinish(theme, target) },
                    modifier = Modifier.semantics {
                        contentDescription = "Lewati onboarding, pakai timer dasar"
                    },
                ) {
                    Text("Lewati")
                }
            }

            when (page) {
                0 -> SlideSiklus()
                1 -> SlideTemaTarget(
                    theme = theme,
                    onTheme = { theme = it },
                    target = target,
                    onTarget = { target = it },
                )
                2 -> SlideJeda()
                else -> SlideIzin()
            }

            Spacer(Modifier.height(ShuuchuuSpacing.md))

            // Indikator halaman 1..4
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = (0..3).joinToString("  ") { if (it == page) "●" else "○" },
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics {
                        contentDescription = "Slide ${page + 1} dari 4"
                    },
                )
            }

            Button(
                onClick = {
                    if (page < 3) page++ else onFinish(theme, target)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(if (page < 3) "Lanjut" else "Mulai Menggunakan")
            }
            if (page > 0) {
                TextButton(
                    onClick = { page-- },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Kembali")
                }
            }
            TextButton(
                onClick = { onFinish(theme, target) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Lewati dulu, pakai timer dasar")
            }
        }
    }
}

@Composable
private fun SlideSiklus() {
    Column(verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.md)) {
        Text(
            text = "集中",
            fontSize = 56.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "Bangun ritme kerja tanpa rasa bersalah",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Fokus → Jeda No HP → Hadiah → Transisi → Ulang. " +
                "Jeda bebas layar ditaruh tepat setelah belajar, sebelum " +
                "hadiah, supaya ingatan sempat mengendap.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ShuuchuuCard {
            Text("1 · Fokus — belajar bersih dengan timer anti-drift", style = MaterialTheme.typography.bodyMedium)
            Text("2 · Jeda No HP — layar hitam tenang, otak merapikan ingatan", style = MaterialTheme.typography.bodyMedium)
            Text("3 · Hadiah — waktu bebas terjadwal, tanpa tombol +5 menit", style = MaterialTheme.typography.bodyMedium)
            Text("4 · Transisi — turunkan ritme sebelum ronde berikutnya", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SlideTemaTarget(
    theme: ThemeMode,
    onTheme: (ThemeMode) -> Unit,
    target: Int,
    onTarget: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.md)) {
        Text(
            text = "Tema & target harian",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Sumi adalah tinta arang gelap (default). Washi adalah " +
                "kertas hangat terang. Keduanya bisa diganti kapan saja " +
                "di tab Aturan.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ShuuchuuCard {
            Text("Tema", style = MaterialTheme.typography.titleMedium)
            ChoiceChips(
                options = listOf(
                    ThemeMode.DARK to "Sumi (Gelap)",
                    ThemeMode.LIGHT to "Washi (Terang)",
                    ThemeMode.SYSTEM to "Sistem",
                ),
                selected = theme,
                onSelect = onTheme,
            )
        }
        ShuuchuuCard {
            Text("Target fokus harian", style = MaterialTheme.typography.titleMedium)
            ChoiceChips(
                options = listOf(60 to "60 mnt", 90 to "90 mnt", 120 to "120 mnt"),
                selected = target,
                onSelect = onTarget,
            )
            Text(
                text = "Target ini penanda ritme, bukan hukuman. " +
                    "Melewati 240 menit sehari akan memunculkan pengingat " +
                    "santai untuk beristirahat.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SlideJeda() {
    Column(verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.md)) {
        Text(
            text = "Jeda dulu, hadiah kemudian",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Saat jeda dan transisi, layar berubah hitam pekat " +
                "(OLED) dengan instruksi mikro yang tenang. Tidak ada " +
                "kata \"gagal\" di aplikasi ini: berhenti di tengah jalan " +
                "diperlakukan sebagai penyesuaian biasa.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ShuuchuuCard {
            Text("Pintu darurat tetap ada", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Layar kunci bisa dibuka darurat dengan menahan " +
                    "sudut kanan bawah 5 detik lalu mengetik kode 36 " +
                    "karakter secara manual. Cukup berat untuk menahan " +
                    "refleks scroll, tetap bisa dilewati saat darurat.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ShuuchuuCard {
            Text("EXP, rank & streak", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Fokus memberi EXP per menit, jeda bersih memberi " +
                    "bonus, dan rank permanen tidak pernah turun. " +
                    "Season berjalan 90 hari.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SlideIzin() {
    Column(verticalArrangement = Arrangement.spacedBy(ShuuchuuSpacing.md)) {
        Text(
            text = "Izin sistem (opsional)",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            text = "Timer dasar berjalan penuh tanpa izin apa pun. Tiga " +
                "izin berikut menguatkan penguncian dan akan diaktifkan " +
                "bertahap dari tab Aturan pada milestone berikutnya — " +
                "belum diminta sekarang.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        PermissionRow(
            title = "Akses Penggunaan",
            description = "Mendeteksi aplikasi yang sedang terbuka untuk " +
                "menampilkan layar kunci dan menghitung screen time. " +
                "Semua data diproses 100% di perangkat.",
        )
        PermissionRow(
            title = "Tampil di Atas Aplikasi Lain",
            description = "Layar hitam tenang menahan pembukaan aplikasi " +
                "terlarang selama sesi. Telepon masuk dan alarm tetap " +
                "selalu bisa diakses.",
        )
        PermissionRow(
            title = "Akses Notifikasi (Hanya Menghitung)",
            description = "Menahan notifikasi selama sesi dan menampilkan " +
                "jumlahnya saat Reward. Isi pesan tidak pernah dibaca " +
                "atau disimpan.",
        )
        Text(
            text = "Shuuchuu tidak mendeklarasikan izin INTERNET: nol " +
                "panggilan jaringan, nol akun, nol iklan.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PermissionRow(title: String, description: String) {
    ShuuchuuCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Nanti",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
