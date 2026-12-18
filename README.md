# Shuuchuu 集中

Aplikasi Android timer fokus dengan siklus jeda offline dan pembatasan
distraksi yang ketat tapi manusiawi:

**Belajar → Istirahat No HP → Reward → Transisi No HP → Ulang**

Timer Pomodoro klasik sering gagal di tiga celah: durasi kaku memotong
flow state, jeda diisi scrolling sehingga memori tidak mengendap, dan
penalti memicu rasa bersalah. Shuuchuu menempatkan jeda bebas layar tepat
setelah belajar (sebelum reward), mengunci cukup ketat untuk menahan
refleks scroll dengan pintu darurat berfriksi tinggi, dan memperlakukan
pelanggaran sebagai sinyal koreksi ringan — bukan penghancur progress.

## Siklus & preset bawaan

Enam mode: `STANDBY`, `FOCUS`, `OFFLINE_REST`, `REWARD`, `COOLDOWN`,
`PREPARE_SLEEP` (kunci malam terjadwal sebelum jam tidur). Urutan siklus
wajib; `OFFLINE_REST` tidak boleh dilompati menuju `REWARD`, dan `REWARD`
tidak bisa diperpanjang.

| Preset | Susunan | Total | Belajar bersih |
| --- | --- | --- | --- |
| Anti-Mager | 10m Belajar → 3m No HP → 5m Reward → 2m Transisi | 20 mnt | 10 mnt |
| Harian | 30m Belajar → 5m No HP → 10m Reward → 2m Transisi | 47 mnt | 30 mnt |
| Blok | 2× (30m Belajar → 7m No HP) → 15m Reward → 3m Transisi | 92 mnt | 60 mnt |

Gamifikasi jangka panjang tanpa hukuman destruktif: EXP per fase, 10 tier
rank permanen (Warrior–Mythical Immortal), season 90 hari, dan streak
harian dengan bonus maksimal +30%.

## Privasi: offline-first

- Izin `INTERNET` **tidak dideklarasikan** — nol panggilan jaringan,
  nol backend, nol iklan, nol akun di v1.0.
- Semua data (log sesi, statistik, aturan aplikasi) tersimpan lokal di
  perangkat (SQLDelight + DataStore).
- Notifikasi yang ditahan hanya dihitung jumlahnya; isi pesan tidak
  pernah dibaca atau disimpan.
- Tidak ada `QUERY_ALL_PACKAGES`, accessibility service, atau device
  admin. Izin special access (usage access, overlay, notification
  access) bersifat opt-in bertahap dan masuk bersama fiturnya di
  milestone M3.

## Stack

Kotlin · Jetpack Compose Material 3 · Hilt + KSP · SQLDelight ·
DataStore Preferences · WorkManager · Gradle version catalog
(`gradle/libs.versions.toml`). Single-module `:app`, package
`com.shuuchuu.app`, minSdk 26, compile/targetSdk 36.

Font Plus Jakarta Sans (SIL OFL 1.1, lihat `docs/licenses/`) dibundel
sebagai static weight; aksara Jepang memakai fallback sistem.

## Build & test

Butuh JDK 21 dan Android SDK (compileSdk 36):

```bash
./gradlew assembleDebug testDebugUnitTest
```

APK debug: `app/build/outputs/apk/debug/app-debug.apk`.
CI (GitHub Actions) menjalankan perintah yang sama pada setiap push dan
pull request, lalu mengunggah APK debug sebagai artifact. Job kedua
membangun bundle release R8 (unsigned di CI) dan memeriksa merged
manifest release bebas izin terlarang (TC-PV-05). Build bertanda
tangan lokal: [`docs/RELEASING.md`](docs/RELEASING.md).

## Status milestone

- [x] **M0** — Setup repo, version catalog, Hilt/KSP, SQLDelight,
  DataStore, WorkManager, design system (Sumi/Washi/OLED, tipografi
  tabular, haptics per fase), layar standby placeholder.
- [x] **M1** — Skema data 6 tabel + seed 3 preset, DataStore kontrak
  penuh, state machine, timer engine anti-drift (dual anchor monotonic +
  wall-clock, overtime cap, hard-timeout failsafe, recovery reboot),
  kalkulator EXP/rank/streak/season, generator kode darurat, unit test.
- [x] **M2** — Vertical slice UI: navigasi 4 tab (hanya STANDBY),
  onboarding 4 slide, StandbyHome interaktif, dialog pre-commitment,
  sesi aktif FOCUS/REWARD dengan overtime, layar kunci in-app OLED +
  Emergency Exit (tahan 5 detik + kode 36 karakter anti-paste),
  orkestrasi blok penuh tercatat ke database + EXP/streak/season.
- [x] **M3** — Integrasi OS: foreground service `specialUse`, overlay
  lintas aplikasi (intersep FOCUS + kunci OLED), usage access,
  notification listener zero-content-inspection (counter saja),
  sensor flip phone, Focus Mode Gate + bypass, DND simpan/pulihkan,
  alarm Prepare Sleep terjadwal (H-15, prompt, snooze 1×), boot &
  timezone receiver, prominent disclosure izin. Tetap tanpa
  `INTERNET` dan `QUERY_ALL_PACKAGES`.
- [x] **M4** — Gamifikasi visual & analitik: StatsScreen 4 tab
  (Harian/Mingguan/Bulanan/Tahunan) dengan heatmap 365 hari 5 tingkat
  yang bisa diketuk, rasio belajar vs screen time, linimasa sesi, top
  aplikasi; Rank & Musim (10 tier, countdown season 90 hari, streak,
  arsip season); RulesSettings lengkap (APP LIST 3 filter + pencarian,
  auto-suggest blokir top 7 hari, impor Focus Mode `FLAG_SUSPENDED`,
  editor preset kustom/bawaan batas BR-06, Hapus Semua Data konfirmasi
  2 langkah); rollup screen time harian WorkManager + refresh
  on-demand (BR-27), idempotent per hari.
- [x] **M5** — QA & hardening: peta 53 ID test case Dok. 06 ke bukti
  ([`docs/QA-MATRIX.md`](docs/QA-MATRIX.md): 31 otomatis, 3 audit,
  19 butuh perangkat fisik via
  [`docs/DEVICE-TEST-CHECKLIST.md`](docs/DEVICE-TEST-CHECKLIST.md)),
  R8 minify + shrink resources, signing release dari properti lokal
  (tanpa keystore di repo), penjaga merged manifest di CI, audit
  kontras WCAG/aksesibilitas/cold-start/leak. Uji OEM/OLED fisik
  adalah checklist pemilik perangkat, belum dijalankan.
- [x] **M6 (kit repo)** — Compliance Play Store: kebijakan privasi
  ID+EN live di GitHub Pages
  (https://ardhi9696.github.io/shuuchuu/privacy.html), listing ID+EN
  terhitung batas karakternya, jawaban Data Safety/IARC/deklarasi FGS
  `specialUse` + izin sensitif + naskah video demo, ikon 512×512 &
  feature graphic 1024×500 programatis (hanko vermilion 集中, sama
  dengan ikon launcher final), rencana 7 screenshot, dan checklist
  rollout — semuanya di [`store/`](store/README.md). Yang tersisa
  adalah langkah pemilik: checklist perangkat fisik, keystore,
  screenshot & video demo, isi email dukungan, Play Console
  (internal → closed → production bertahap) mengikuti
  [`store/ROLLOUT-CHECKLIST.md`](store/ROLLOUT-CHECKLIST.md).

Detail arsitektur dan catatan keputusan: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
dan [`docs/MILESTONE-STATUS.md`](docs/MILESTONE-STATUS.md).
