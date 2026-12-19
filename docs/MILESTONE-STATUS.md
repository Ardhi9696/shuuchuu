# Status Milestone

Catatan jujur apa yang sudah dan belum dikerjakan, beserta keputusan
implementasi yang diambil di M0–M6.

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

### M3 — Integrasi OS & strict blocker
- `PermissionChecker` + dialog prominent disclosure (microcopy Dok. 05)
  untuk 3 izin inti (usage access, overlay, akses notifikasi) dan
  opsional (notifikasi runtime, alarm tepat waktu, DND, deteksi
  panggilan). Onboarding slide izin dan tab Aturan benar-benar bisa
  mengaktifkan; "lewati" tetap sah dan timer dasar tetap jalan
  (BR-12). Banner degradasi di Beranda bila izin inti belum lengkap;
  cabut izin tengah sesi menurunkan mode tanpa crash (BR-29).
- `InstalledAppsProvider` via `<queries>` MAIN/LAUNCHER (+HOME, DIAL,
  SET_ALARM, SystemUI) tanpa `QUERY_ALL_PACKAGES`; whitelist sistem
  (dialer, alarm, SystemUI) di-seed ke `app_rules` sebagai
  always-allowed. UI kelola daftar aplikasi lengkap adalah M4;
  aturan blokir/mute per aplikasi dibaca dari `app_rules`.
- `ShuuchuuMonitorService` foreground `specialUse` + property subtype,
  notifikasi persisten fase/sisa waktu, receiver SCREEN_ON/OFF
  (polling berhenti saat layar mati), START_STICKY, berhenti total
  saat STANDBY. Alarm cadangan akhir fase sebagai mitigasi OEM.
- `ForegroundAppDetector` polling UsageEvents 600 ms saat layar
  menyala + `OverlayWindowManager` `TYPE_APPLICATION_OVERLAY` #000000
  tanpa `FLAG_KEEP_SCREEN_ON`: app terlarang di FOCUS kena intersep,
  OFFLINE_REST/COOLDOWN/PREPARE_SLEEP kena layar kunci OLED lintas
  aplikasi (komponen M2 dipakai ulang, Emergency Exit berfungsi dari
  overlay). Pengecualian mutlak dialer/darurat/alarm/SystemUI/paket
  sendiri; panggilan aktif menyingkirkan overlay (BR-13/BR-18).
- `ShuuchuuNotificationListener` zero content inspection (BR-28):
  hanya paket, flag ongoing, kategori, dan key yang dibaca; yang
  disimpan hanya counter integer. DND opsional menyimpan
  `pre_lock_dnd_filter`, menyetel filter alarm-saja saat kunci, dan
  memulihkannya persis saat keluar mode restriktif (BR-05).
- Focus Mode Gate: deteksi `FLAG_SUSPENDED` (API 28+). **Perubahan
  perilaku 2026-12-18 atas permintaan user (uji perangkat): gerbang
  keras** — toggle Focus/DND yang aktif wajib benar-benar ON di OS
  sebelum sesi boleh mulai; dialog pre-commitment menunjukkan status
  tiap gerbang + tombol membuka pengaturan OS (rantai intent fallback
  Digital Wellbeing/DND), status dicek ulang saat kembali (onResume)
  dan saat tombol mulai ditekan. Jalur bypass "mode pengunci Shuuchuu"
  versi spec BR-14 dihapus; jalan keluar sadar adalah mematikan
  toggle. DND dengan akses kebijakan disyalakan Shuuchuu sendiri sejak
  FOCUS (bukan hanya fase kunci) dan dipulihkan di REWARD/STANDBY. Flip Phone: sensor gravitasi
  (fallback akselerometer low-pass), grace 10 detik, peringatan
  getar detik 2/8, bonus jeda bersih hangus bila lewat (BR-15).
- AlarmManager Prepare Sleep terjadwal: pengingat H-15, mulai kunci,
  jam bangun, prompt intersep 1 menit saat FOCUS + snooze 1× 10
  menit (BR-04), fallback inexact bila exact alarm ditolak (status
  jujur di Aturan). Jadwal bisa diatur di Aturan (jam tidur/bangun
  stepper ±30 menit, kunci 30/45/60/90 menit). Boot receiver
  memulihkan sesi/overlay + jadwal ulang (BR-10); timezone receiver
  menjadwalkan ulang mengikuti waktu lokal baru (BR-30).
- Logic keputusan OS murni di `domain/oslogic` (overlay, notifikasi,
  gate, DND, boot, flip grace, jadwal tidur) dengan unit test JVM;
  test penjaga manifest melarang izin terlarang v1.0 dan mengaudit
  listener bebas akses konten notifikasi.

### M4 — Gamifikasi visual, statistik & RulesSettings lengkap
- `DailyUsageRollupWorker` WorkManager periodik 24 jam (flex 6 jam,
  unique KEEP, dijadwalkan saat aplikasi start) + refresh on-demand
  saat tab Statistik/Aturan dibuka (BR-27). Screen time dihitung dari
  pasangan event UsageEvents RESUMED/PAUSED per hari kalender lokal,
  mengejar hari tertinggal maks 14 hari, diterapkan idempotent per
  hari (baris hari itu diganti utuh dalam satu transaksi,
  `standby_screen_ms` diselaraskan tanpa mengubah kolom lain),
  `last_usage_rollup_date` ter-update. Tanpa izin usage access tidak
  ada angka karangan: worker selesai tanpa menulis dan UI menampilkan
  degradasi jujur + tombol Periksa Izin.
- StatsScreen 4 tab dari data DB nyata: Harian (fokus vs target,
  banner soft-cap 240 menit BR-25, rasio belajar vs screen time,
  linimasa sesi per blok, top aplikasi hari ini), Mingguan (7 hari),
  Bulanan (bulan kalender berjalan + top aplikasi bulan ini) dengan
  grafik batang harian, Tahunan heatmap 365 hari Canvas 53×7 skala
  Level 0–4 persis Dok. 02 (0 / 1–29 / 30–59 / 60–119 / ≥120 menit),
  sel bisa diketuk untuk tanggal + menit, legenda, empty state
  microcopy Dok. 05.
- RankSeasonScreen penuh: kartu tier aktif + progress EXP ke tier
  berikut, tangga 10 rank (aktif ditandai, tercapai ✓, terkunci
  redup), countdown season 90 hari (hari ke-x, sisa hari, tanggal
  berakhir), streak + bonus %, arsip `season_archives` atau empty
  state Dok. 05. Rank tidak pernah turun.
- RulesSettingsScreen penuh (LazyColumn): APP LIST dari
  `InstalledAppsProvider` + `app_rules` dengan 3 filter kategori
  (Diblokir / Notifikasi ditahan / Pengecualian) + Semua + pencarian,
  ubah kategori per aplikasi tersimpan eksklusif, whitelist mutlak
  telepon/alarm tidak bisa diubah; auto-suggest blokir top pemakaian
  7 hari; impor aplikasi `FLAG_SUSPENDED` Focus Mode OS sebagai
  Diblokir; editor preset (ubah durasi 3 bawaan, nama bawaan tetap;
  buat/hapus preset kustom, validasi BR-06 + nama unik inline, pratinjau
  EXP dari calculator, preset kustom muncul di Beranda dan bisa
  dipakai sesi penuh); jadwal Prepare Sleep, toggle tema/penguncian,
  status izin + periksa; Hapus Semua Data konfirmasi 2 langkah warna
  Kurenai + ikon peringatan (BR-29) membersihkan 6 tabel (preset
  kustom terhapus, durasi bawaan kembali seed) + DataStore, membatalkan
  service/alarm tidur/rollup terjadwal, kembali ke onboarding.
- Logic murni baru di `domain/stats` (agregasi mingguan/bulanan/365,
  level heatmap, rasio belajar, countdown season, kategori/filter app
  list, auto-suggest, saran suspended, validasi editor preset,
  sanitasi + durasi foreground rollup, hari rollup tertinggal) dengan
  unit test JVM, ditambah test in-memory rollup idempotent, CRUD
  preset, kategori aplikasi, dan wipe 6 tabel + DataStore.

### M5 — QA matriks, hardening release, audit
- `docs/QA-MATRIX.md`: seluruh ID test case Dok. 06 dipetakan ke
  bukti (spec menyebut 52, enumerasinya 53 ID). 31 lulus unit test,
  3 lulus audit kode, 19 butuh perangkat fisik dengan langkah persis
  di `docs/DEVICE-TEST-CHECKLIST.md`. Exit criteria §6.9 belum
  terpenuhi sampai checklist P0 fisik selesai; TC-PV-05 terpenuhi
  dan dicek CI tiap push.
- Release hardening: R8 `isMinifyEnabled` + `isShrinkResources`,
  `proguard-rules.pro` minimal (worker + paket DB SQLDelight),
  versionCode 1 / versionName 1.0.0. Signing release membaca
  `SHUUCHUU_KEYSTORE_*` dari gradle property/environment lokal;
  tanpa nilai itu (CI) bundle unsigned tetap terbangun. Keystore
  tidak pernah masuk repo (`docs/RELEASING.md`).
- CI job kedua: `bundleRelease` + `scripts/verify-release-manifest.py`
  atas merged manifest release (gagal bila izin terlarang/tidak
  terdokumentasi hadir) + artifact AAB unsigned. Manifest mendapat
  penjaga `tools:node="remove"` untuk 5 izin terlarang TC-PV-05 agar
  library tidak bisa menyelipkannya.
- `allowBackup=false` dipertahankan (data screen time/sesi sensitif)
  + `dataExtractionRules` mengecualikan semua domain (lapis kedua).
- Audit aksesibilitas: kontras teks utama Sumi/Washi/OLED ≥4,5:1
  teruji otomatis; `LockTextMuted` diperbaiki 3,30→5,06:1. Touch
  target komponen Material3 ≥48dp (minimumInteractiveComponentSize),
  CTA `heightIn(min=52/56dp)` agar font 2,0× tidak memotong, glyph
  stepper/tab ber-`contentDescription` Indonesia. TalkBack nyata
  masuk checklist perangkat.
- Audit performa/leak: query heatmap 365 baris teruji benar di
  in-memory (batas JVM longgar, bukan klaim 50 ms perangkat);
  `Application.onCreate` hanya kanal notifikasi, enqueue WorkManager
  + DataStore + alarm ke latar belakang; service/sensor/overlay/
  receiver register-unregister berpasangan, scope dibatalkan di
  `onDestroy`, receiver memakai `goAsync`.
- Bug ditemukan & diperbaiki: atribusi tanggal fase memakai tanggal
  selesai sehingga FOCUS lintas tengah malam tercatat di hari
  berikutnya (TC-DT-03) — sekarang tanggal mulai fase, summary blok
  mengikuti tanggal fase pertama. Soft-cap terpusat di
  `StatsLogic.isSoftCapReached` (TC-DT-01).

### M6 — Compliance kit & aset Play Store (bagian repo)
- `store/` berisi kit lengkap: kebijakan privasi ID+EN
  (`privacy-policy-id.md`, `privacy-policy-en.md`) yang klaimnya
  sesuai kode nyata (tanpa `INTERNET`, data lokal, listener
  counter-only, `allowBackup=false`, daftar izin persis manifest),
  versi HTML statis `store/site/privacy.html` (tanpa JS/tracker/font
  eksternal), listing ID+EN dengan batas karakter terhitung
  (`store/check-listing.py`: judul 30/30, singkat 78/80 & 75/80,
  lengkap 2610/4000 & 2609/4000), jawaban Play Console
  (`play-console-answers.md`: Data Safety No, IARC, Ads No, target
  18+, deklarasi FGS `specialUse` + dampak penolakan, justifikasi
  izin sensitif, naskah video demo 45–60 detik), rencana 7 screenshot
  ID+EN (`SCREENSHOTS.md`, diambil pemilik di HP — bukan mockup), dan
  `ROLLOUT-CHECKLIST.md` urutan langkah pemilik sampai production
  staged 10/25/50/100 + pantau Android Vitals + halt/rollback.
- Kebijakan privasi **live** di GitHub Pages dari branch yatim
  `gh-pages` (hanya `index.html` + `privacy.html`):
  https://ardhi9696.github.io/shuuchuu/privacy.html — terverifikasi
  HTTP 200 pada 18 Desember 2026. API pengaktifan Pages menolak token
  (403), tetapi situs terbangun otomatis dari branch-nya; langkah
  manual + cara menerbitkan ulang ada di `store/README.md`.
  Placeholder email dukungan di halaman live **wajib diganti pemilik**
  sebelum submit Play Console.
- Aset grafis programatis (`store/generate-assets.py`, PIL): ikon
  `store/assets/icon-512.png` 512×512 dan feature graphic
  `store/assets/feature-graphic-1024x500.png` 1024×500 — cap hanko
  lingkaran Torii Vermilion berisi kanji 集中 (Noto Serif CJK JP
  Bold) di atas Sumi, diagram siklus 4 fase berwarna. Dimensi/format
  terverifikasi `file` + PIL dan dilihat visual.
- Ikon launcher final menggantikan ikon sementara M0: adaptive icon
  vector hanko yang sama (outline kanji diekstrak dari font CJK),
  latar Sumi; dibuktikan build CI.

## Keputusan yang dicatat

- **Manifest bertahap.** M0–M2 hanya `VIBRATE` + `<queries>`; M3
  mendeklarasikan izin yang benar-benar dipakai komponennya:
  `PACKAGE_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE`,
  `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`,
  `SCHEDULE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`,
  `ACCESS_NOTIFICATION_POLICY`, `READ_PHONE_STATE`, `VIBRATE`.
  `INTERNET`, `ACCESS_NETWORK_STATE`, `QUERY_ALL_PACKAGES`,
  accessibility, dan device admin tidak dideklarasikan di v1.0.
- **Tanpa `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.** Risiko penolakan
  Play tidak sebanding; tab Aturan membuka layar pengecualian baterai
  sistem dan alarm cadangan fase menjaga transisi bila OEM membunuh
  service. `WAKE_LOCK` juga tidak dideklarasikan sendiri (alarm
  `RTC_WAKEUP` tidak membutuhkannya).
- **Launcher bebas di FOCUS, tertutup di mode kunci.** Home screen
  tidak diintersep saat FOCUS kecuali ada aturan blokir eksplisit;
  di OFFLINE_REST/COOLDOWN/PREPARE_SLEEP overlay tetap di atas home
  supaya kunci tidak bisa dilewati tombol Home.
- **Blok terpotong jadwal tidur** diselesaikan parsial: EXP fase yang
  sudah dijalani dihitung, bonus blok utuh tidak. OFFLINE_REST/
  COOLDOWN tidak dipotong jadwal tidur; evaluasi diulang setelah
  blok selesai.
- **Rollup WorkManager harian adalah M4** (Dok. 08), bukan M3.
- **Screen time = total foreground di luar Shuuchuu.** Rollup tidak
  memisahkan menit di dalam sesi kunci secara presisi per menit;
  rasio belajar memakai total foreground tercatat hari itu sebagai
  pembanding screen time STANDBY. Aplikasi yang sudah foreground
  sebelum tengah malam baru terhitung sejak event resume berikutnya.
- **Kategori aplikasi eksklusif di UI M4.** Satu aplikasi satu
  kategori (Diblokir / Notifikasi ditahan / Pengecualian / Netral);
  flag DB tetap tiga boolean dan pengecualian menang atas blokir/mute
  pada keputusan overlay/notifikasi.
- **Nama preset bawaan tidak bisa diganti** di editor (durasi bebas);
  preset kustom bebas nama unik + hapus. Siklus per blok editor
  dibatasi 1–4× agar total blok tetap masuk akal.
- **`allowBackup = false`** final untuk v1.0 (data lokal sensitif
  perilaku) + `dataExtractionRules` mengecualikan semua domain.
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
- **Aplikasi mati melewati akhir fase:** sejak M3 service + alarm
  cadangan fase menjalankan transisi di latar belakang; bila proses
  tetap mati melewati akhir fase, fase ditutup saat aplikasi/service
  hidup lagi dan fase berikutnya beranchor dari saat itu.
- **Ikon launcher final sejak M6**: hanko vermilion + kanji 集中,
  identik dengan ikon Play Store 512×512.
- **R8/minify + shrink resources aktif sejak M5**; signing hanya dari
  properti lokal pemilik, CI membangun unsigned.

## Belum dikerjakan (langkah pemilik, bukan bagian repo)

- Uji perangkat fisik/OEM/OLED/API 26: checklist siap di
  `docs/DEVICE-TEST-CHECKLIST.md`, dijalankan pemilik perangkat.
- Isi email dukungan asli menggantikan placeholder di kebijakan
  privasi + listing, lalu terbitkan ulang halaman Pages.
- Keystore release + build AAB bertanda tangan (`docs/RELEASING.md`).
- Screenshot 7 layar + video demo reviewer di HP fisik.
- Play Console: internal testing → closed testing (syarat
  tester/durasi mengikuti akun) → production staged rollout,
  mengikuti `store/ROLLOUT-CHECKLIST.md`.

## Perbaikan UI/UX dari screenshot perangkat (2026-12-18)

- ColorScheme dilengkapi semua slot Material (sebelumnya field kosong
  jatuh ke lavender baseline: chip terpilih, indikator nav, track
  progress). Progress bar custom tanpa stop-dot; rasio belajar dua
  segmen bambu/indigo.
- Semantik warna: status Aktif + switch ON = Take/bambu; Kurenai hanya
  destruktif; label kategori app list per semantik.
- Layar FOCUS: cincin 14dp + track terbaca, komposisi terpusat optis,
  tombol di zona jempol. Kartu preset: chip fase + radio ringkas.
  Chip kategori app list FlowRow (tidak terpotong). Tipografi semua
  gaya Plus Jakarta Sans. Format ribuan Indonesia konsisten.
- Saran blokir + top app statistik mengecualikan launcher/SystemUI/
  Shuuchuu. Label tidur Beranda jujur saat jadwal nonaktif. Linimasa
  "Batal" menjadi "Berhenti lebih awal" (anti-guilt).

## Restruktur Aturan + akun lokal (2026-12-18, temuan perangkat)

- Tab Aturan menjadi hub menu section (Akun, Preset Siklus, Aplikasi
  & Notifikasi, Penguncian & Sensor, Jadwal Prepare Sleep, Status
  Izin, Tema, Data & Privasi) dengan ringkasan status per baris;
  tiap section sub-halaman sendiri, tombol kembali + back sistem ke
  hub. Daftar aplikasi hanya dirender di section-nya; preset 1 tap
  dari hub. Tombol Periksa Izin dari Beranda/Statistik mendarat
  langsung di section Izin; avatar Beranda membuka section Akun.
- Default tema onboarding ditegaskan Sumi (DARK) untuk pengguna baru:
  akar laporan "default Sistem" adalah state UI yang masih membawa
  tema lama setelah Hapus Semua Data; wipe kini mereset preferensi
  state ke default penuh dan onboarding mengikuti nilai awal terbaru.
  Preferensi tema tersimpan pengguna lama tidak diubah paksa.
- Fitur akun lokal (persiapan sinkronisasi cloud nanti): section Akun
  dengan foto profil via Photo Picker (tanpa izin storage; disalin,
  di-downscale maks 512px, orientasi EXIF diterapkan, disimpan
  internal), nama tampilan + email tervalidasi, avatar+nama di header
  Beranda. Model `user_profile` (migrasi DB v1→v2): account_id UUID
  stabil, created_at/updated_at, sync_status LOCAL_ONLY. UI jujur:
  sinkronisasi cloud belum aktif, tidak ada data dikirim, tanpa
  password/login palsu, tetap tanpa izin INTERNET. Hapus Semua Data
  ikut menghapus profil + file foto. Rencana sync berikutnya:
  hubungkan account_id ini ke identitas cloud saat backend dipilih,
  lalu migrasi sync_status + antrian perubahan; privacy policy dan
  Data Safety harus diperbarui sebelum fitur itu dirilis.

## Belum terverifikasi

- Tampilan & interaksi di perangkat fisik / emulator: siklus penuh
  Anti-Mager dan Blok end-to-end, tahan 5 detik Emergency Exit,
  keyboard input kode, dan rotasi layar belum diuji di perangkat
  (verifikasi saat ini compile + unit test via CI).
- Perilaku M3 di perangkat fisik: telepon masuk menyingkirkan
  overlay, alarm sistem berbunyi, reboot di tengah kunci, cabut
  izin tengah sesi, kalibrasi sensor flip per OEM, Focus Mode
  `FLAG_SUSPENDED` per ROM, dan audit Logcat bebas isi notifikasi
  (TC-PV-01) belum diuji di perangkat.
- Perilaku getar, font fallback kanji, dan kontras di layar OLED nyata.
- M4 di perangkat fisik: kemulusan heatmap 365 hari + ketuk sel,
  akurasi screen time UsageEvents per OEM, daftar aplikasi besar di
  APP LIST, dan rollup WorkManager saat perangkat lama tidak dibuka.

## Perbaikan tema onboarding live-apply (2026-12-18, screenshot perangkat)

- Akar bug "baru mulai udah darkmode, chip Sistem terpilih, gak auto
  berubah": tema onboarding adalah state lokal terpisah dari preferensi
  yang diterapkan root Activity, jadi chip terpilih, tema tampil, dan
  nilai tersimpan bisa saling menyimpang dan mengetuk chip tidak
  mengubah tampilan sampai onboarding selesai. Sekarang satu sumber
  kebenaran: chip membaca `preferences.themeMode`, ketukan langsung
  menerapkan ke state UI (live preview di onboarding dan section Tema
  Aturan) sekaligus menyimpan nilai yang sama; `completeOnboarding`
  tidak lagi menerima tema sehingga jalur Lewati tidak bisa menyimpan
  nilai lain. Pengguna baru / setelah wipe (kunci tema kosong) mulai
  Sumi via `ThemeSelectionPolicy.initialTheme`; preferensi tersimpan
  pengguna lama menang. Ada unit test kebijakannya.
- Chip pilihan (`ChoiceChips`: tema, target harian, durasi kunci
  tidur) kini berbobot sama (`weight(1f)`) dengan label satu baris
  tanpa membungkus di tengah kata ("Sist/em" hilang); label tema
  onboarding dipendekkan jadi Sumi/Washi/Sistem.

## Default tema Sistem + alarm transisi fase (2026-12-18, laporan user)

- **Default tema = Sistem** (keputusan user, menggantikan default
  Sumi sebelumnya): pengguna baru / setelah Hapus Semua Data mulai
  dari Sistem mengikuti perangkat; preferensi tersimpan tetap menang;
  live-apply + chip satu baris tetap. Copy onboarding disesuaikan.
- **Alarm transisi fase**: setiap perpindahan fase otomatis (FOCUS,
  OFFLINE_REST, REWARD, COOLDOWN/blok tuntas, PREPARE_SLEEP selesai)
  membunyikan nada alarm sistem lewat stream ALARM (filter DND
  "alarm saja" dari Shuuchuu sendiri tidak membisukannya), getar pola
  fase, dan notifikasi heads-up kanal HIGH `shuuchuu_phase_alarm`
  (bypass DND bila akses kebijakan ada) dengan tombol Oke. Bunyi
  berhenti saat Oke/aksi ditekan atau otomatis 30 detik. Telepon
  aktif: bunyi/getar dilewati. Aksi manual (selesai lebih cepat,
  emergency) tidak berbunyi. Satu `PhaseAlarmController` dengan
  dedupe per transisi melayani tick UI, service, dan alarm cadangan,
  jadi bekerja di latar/layar mati selama service hidup.
- **Keputusan FOCUS selesai**: alarm + pilihan Oke, Istirahat vs
  Overtime di layar aktif dan aksi notifikasi. Jendela keputusan
  60 detik; overtime terhitung selama menunggu (cap +30 BR-07 dari
  00:00 tetap), tanpa respons otomatis istirahat. Logic murni
  `PhaseAlarmPolicy` + test; orkestrasi diuji timeout/chooseRest.
- **Gerbang Reward (user 2026-12-18)**: toggle Gerbang Focus aktif +
  Focus Mode OS masih ON saat OFFLINE_REST selesai menuju REWARD =
  REWARD tidak mulai sebelum Focus dimatikan. Alarm + layar kunci
  "Matikan Focus Mode OS" + tombol Buka Focus Mode OS (overlay
  menyingkir khusus Wellbeing/Pengaturan selama menunggu) + aksi
  notifikasi; tick 600 ms mendeteksi OFF lalu REWARD mulai otomatis
  dengan alarm konfirmasi transisi. DND dipulihkan saat REWARD
  benar-benar mulai. Menunggu ditampilkan detiknya, Emergency Exit
  tetap ada, batasnya hard-timeout kunci BR-09. Toggle mati atau
  Focus tidak terdeteksi = REWARD langsung mulai. REST menuju FOCUS
  siklus Blok berikutnya tidak digerbang. Alarm REWARD selesai →
  COOLDOWN berbunyi langsung saat timer habis, termasuk dari
  aplikasi lain/layar mati (service tick).

## Fix notifikasi/confirm/ringtone v1.0.2 (2026-12-19, uji perangkat)

- Akar tap aksi notifikasi tidak berpengaruh: PendingIntent broadcast
  hanya `Intent(action).setPackage(...)` ke receiver manifest tanpa
  intent-filter, sehingga tidak ter-resolve. Sekarang intent eksplisit
  ke `PhaseTransitionReceiver`, routing aksi murni teruji, kegagalan
  dicatat log dan alarm hanya berhenti bila menunggu benar-benar usai.
- Heads-up: kanal lama `shuuchuu_phase_alarm` senyap + tanpa getar
  sehingga tidak peek dan importance tidak bisa diubah setelah
  terbuat. Kanal baru `shuuchuu_phase_alarm_v2` IMPORTANCE_HIGH,
  getar, kategori alarm, visibility public, bypass DND; builder
  PRIORITY_HIGH. Tanpa USE_FULL_SCREEN_INTENT (floating cukup dan
  menghindari deklarasi Play khusus alarm/panggilan); OEM/lockscreen
  tetap dapat menahan peek sesuai pengaturan user.
- Confirm persisten: transisi timer selesai (REST→FOCUS/REWARD,
  REWARD→COOLDOWN, COOLDOWN→STANDBY, PREPARE_SLEEP→STANDBY, overtime
  cap→REST) berhenti di `pending_transition_to` DataStore. Timer
  berikutnya belum jalan, lama menunggu tampil, pulih setelah process
  death/reboot, EXP fase dihitung sekali saat confirm dengan durasi
  terencana. FOCUS 00:00 tetap pilihan Oke/Overtime tanpa auto-rest.
  Gerbang Reward: Focus OFF saja tidak cukup, tetap confirm. Satu-
  satunya pindah tanpa confirm adalah hard-timeout keselamatan mode
  kunci BR-09 dan aksi manual/emergency user sendiri.
- Nada: ringtone default TYPE_RINGTONE loop lewat USAGE_ALARM (DND
  alarm-saja Shuuchuu tidak membisukan), getar berulang tiap 5 detik,
  berhenti hanya setelah confirm/pilihan; panggilan aktif membisukan
  sementara lalu lanjut bila masih menunggu.
