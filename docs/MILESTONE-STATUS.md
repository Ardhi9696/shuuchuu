# Status Milestone

Catatan jujur apa yang sudah dan belum dikerjakan, beserta keputusan
implementasi yang diambil di M0–M2.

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

### M2 — Vertical slice UI (timer dasar tanpa izin special access)
- Navigasi state-based 4 tab (Beranda, Statistik, Rank, Aturan) yang
  hanya hidup saat STANDBY dan di-unmount total saat sesi aktif.
  Tab Statistik/Rank/Aturan ringkas berbasis data nyata (EXP, rank,
  streak, fokus hari ini) dengan penanda jujur fitur penuh M4.
- Onboarding 4 slide: siklus, tema Sumi/Washi/Sistem + target harian
  60/90/120 tersimpan, jeda & pintu darurat, penjelasan 3 izin opsional
  tanpa meminta izin OS (itu M3). Lewati langsung ke timer dasar.
- StandbyHome interaktif: kartu rank/streak + target hari ini dari
  data nyata, 3 preset dari database bisa dipilih (+EXP dasar),
  banner soft-cap 240 menit dan banner mode dasar yang bisa ditutup,
  pintasan Prepare Sleep manual.
- Dialog pre-commitment: ringkasan preset + toggle Focus Gate/Flip/DND
  tersimpan dengan keterangan jujur penegakan OS-nya M3.
- Orkestrasi sesi nyata (`SessionOrchestrator`): blok penuh
  FOCUS → OFFLINE_REST → (siklus berikut) → REWARD → COOLDOWN →
  STANDBY, tiap fase tercatat `session_logs`, akhir blok mengupdate
  `daily_summaries`, EXP all-time/season, streak, dan season rollover
  90 hari terarsip. Tick dari anchor monotonic; pemulihan process
  death/reboot dari anchor DataStore.
- ActiveSession FOCUS (cincin vermilion, konfirmasi batal <10 menit,
  pilihan overtime cap +30:00) dan REWARD (cincin Kin, tanpa tombol
  +5 menit, selesai otomatis). Layar kunci in-app OLED #000000 untuk
  OFFLINE_REST/COOLDOWN/PREPARE_SLEEP dengan microcopy rotasi, napas
  4-4-6, dan Emergency Exit tahan sudut 5 detik + kode 36 karakter
  grup 6x6 anti-paste, penalti 50% EXP blok berjalan.
- Tema mengikuti preferensi dan bisa diganti dari onboarding/Aturan.
  Manifest tetap hanya `VIBRATE`; tidak ada izin baru di M2.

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
- **Navigasi state-based, bukan library.** Bottom nav + pemilihan
  layar dari mode sesi cukup dengan state Compose; menghindari
  dependency navigasi dan risiko compile-nya. Ikon tab memakai glyph
  teks berlabel Bahasa Indonesia, bukan material-icons-extended.
- **Bonus streak diterapkan dari streak terkumpul sebelum blok.**
  Blok pertama memberi EXP dasar persis contoh spec (280/480/830 pada
  streak 0); blok hari ini menaikkan streak untuk blok berikutnya.
- **REWARD selesai lebih cepat bukan bypass.** Tombol resmi
  "Selesai & Masuk Transisi" tidak menggugurkan bonus blok utuh.
- **Bonus blok utuh butuh seluruh fase tercatat.** Emergency di
  COOLDOWN menghitung bonus sebelum penalti 50% (TC-EE-05: Harian
  480 → 240); emergency sebelum COOLDOWN tidak mendapat bonus.
  Fase emergency rest/cooldown tercatat was_clean=1 +
  is_emergency_exit=1 agar bonus flat fase yang dijalani ikut
  terhitung; statistik jeda bersih mengecualikan log emergency.
- **Anti-paste kode darurat bersifat praktis.** Perubahan input yang
  menambah >1 karakter sekaligus ditolak; ini bukan pemblokiran
  clipboard level OS, toolbar paste keyboard masih bisa muncul tapi
  hasilnya tidak tertulis.
- **Aplikasi mati melewati akhir fase:** fase ditutup saat aplikasi
  dibuka lagi dan fase berikutnya beranchor dari saat itu. Penegakan
  latar belakang (service/alarm) adalah M3.
- **Ikon launcher sementara** (lingkaran hanko vermilion vektor); ikon
  final adalah pekerjaan M6.
- **R8/minify release belum aktif**; hardening adalah pekerjaan M5.

## Belum dikerjakan (bukan bagian M0–M2)

- **M3 berikutnya:** integrasi OS — foreground service specialUse,
  overlay lintas aplikasi, usage access, notification listener
  (counter saja), sensor flip phone, Focus Mode Gate, DND, alarm
  Prepare Sleep terjadwal, boot/timezone receiver, prominent
  disclosure izin.
- M4 gamifikasi visual/statistik heatmap/app list/pengaturan lengkap,
  M5 QA perangkat, M6 compliance Play Store.

## Belum terverifikasi

- Tampilan & interaksi di perangkat fisik / emulator: siklus penuh
  Anti-Mager dan Blok end-to-end, tahan 5 detik Emergency Exit,
  keyboard input kode, dan rotasi layar belum diuji di perangkat
  (verifikasi saat ini compile + unit test via CI).
- Perilaku getar, font fallback kanji, dan kontras di layar OLED nyata.
