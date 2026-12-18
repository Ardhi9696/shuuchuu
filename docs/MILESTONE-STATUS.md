# Status Milestone

Catatan jujur apa yang sudah dan belum dikerjakan, beserta keputusan
implementasi yang diambil di M0/M1.

## Selesai

### M0 — Setup & design system
- Proyek Android single-module `:app`, `com.shuuchuu.app`, minSdk 26,
  compile/targetSdk 36, Gradle 8.13 wrapper, version catalog.
- Hilt + KSP, Compose Material 3, SQLDelight (`verifyMigrations = true`),
  DataStore Preferences, WorkManager terhubung lewat `HiltWorkerFactory`
  (worker pertama, rollup harian, adalah pekerjaan M4).
- Design system: palet Sumi (gelap, default) / Washi (terang) / OLED
  lock, skala heatmap 5 tingkat, tipografi dengan `timerHero` 64sp
  tabular numerals, shape, spacing 4dp, motion, pola getar per fase.
- Font Plus Jakarta Sans static (Regular/Medium/SemiBold/Bold) dibundel
  dari upstream resmi di bawah lisensi OFL 1.1
  (`docs/licenses/PlusJakartaSans-OFL.txt`). Kanji 集中 memakai fallback
  sistem karena font ini tidak memuat glyph Jepang.
- `MainActivity` menampilkan layar standby placeholder (nama, siklus,
  3 kartu preset, tombol Mulai Fokus nonaktif berlabel jujur) untuk
  membuktikan tema dan UI ter-compile. Preview Compose Sumi & Washi
  tersedia di file yang sama.

### M1 — Data & core engine
- Skema SQLDelight 6 tabel + indeks + seed 3 preset + query operasional
  (heatmap tahunan, top aplikasi 7 hari, fokus hari ini, malam tidur
  bersih) dan query pendukung CRUD/upsert.
- `SessionPreferencesDataStore` dengan seluruh kunci kontrak dan default
  persis (mode, anchor, gamifikasi, jadwal tidur, toggle, tema,
  onboarding, rollup, soft cap), typed dengan enum mode/tema.
- `ClockProvider` + implementasi Android + fake untuk test.
- Model domain: mode, preset dengan validasi batas durasi, state sesi
  dual anchor, 10 rank tier.
- Engine: state machine transisi sah + penolakan eksplisit, timer
  anti-drift (monotonic, anti-manipulasi jam, overtime cap +30 mnt,
  hard-timeout 30 mnt/10 jam, recovery reboot, ambang batal 10 mnt),
  kalkulator EXP/rank/season, streak, generator kode darurat 36 karakter
  dari `SecureRandom` (sumber acak bisa di-inject untuk test).
- Unit test JVM memetakan TC-SM-01/02, TC-TM-01..07, TC-GM-01..09,
  ditambah test database in-memory dan pemetaan preferensi.

## Keputusan yang dicatat

- **Manifest awal minimal.** Hanya `VIBRATE` + `<queries>` launcher.
  Izin special access (usage stats, overlay, notification listener,
  foreground service, exact alarm, boot receiver, dst.) sengaja belum
  dideklarasikan karena komponennya belum ada; deklarasi masuk di M3
  bersama implementasinya. `INTERNET`, `QUERY_ALL_PACKAGES`,
  accessibility, dan device admin tidak akan dideklarasikan di v1.0.
- **`allowBackup = false`** untuk saat ini (data lokal sensitif
  perilaku); ditinjau ulang sebelum rilis M6.
- **Wipe data** dipecah per tabel dalam satu transaksi repository,
  karena SQLDelight tidak mendukung BEGIN/COMMIT di file `.sq`.
- **Versi library** stabil terbaru yang terverifikasi dari metadata
  Maven, dipadukan dengan kombinasi yang sudah terbukti di proyek
  penulis: AGP 8.13.2, Kotlin 2.3.21, KSP 2.3.16, Compose BOM
  2026.02.00, Hilt 2.58 (≥2.59 mewajibkan AGP 9+; 2.57.2 mentok metadata Kotlin 2.2), androidx.hilt 1.3.0, WorkManager 2.12.0,
  SQLDelight 2.1.0, DataStore 1.1.2.
- **Ikon launcher sementara** (lingkaran hanko vermilion vektor); ikon
  final adalah pekerjaan M6.
- **R8/minify release belum aktif**; hardening adalah pekerjaan M5.

## Belum dikerjakan (bukan bagian M0/M1)

- **M2 berikutnya:** navigasi 4 tab, onboarding, StandbyHomeScreen
  interaktif, dialog pre-commitment, ActiveSessionScreen (overtime
  FOCUS, REWARD tanpa tombol +5), layar kunci in-app OLED + Emergency
  Exit (tahan 5 detik + ketik kode 36 karakter anti-paste).
- M3 integrasi OS, M4 gamifikasi visual/statistik/pengaturan, M5 QA
  perangkat, M6 compliance Play Store.

## Belum terverifikasi

- Tampilan di perangkat fisik / emulator (preview Compose belum dilihat
  di perangkat; verifikasi saat ini compile + unit test via CI).
- Perilaku getar, font fallback kanji, dan kontras di layar OLED nyata.
