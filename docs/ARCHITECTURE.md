# Arsitektur Shuuchuu

Ringkasan arsitektur hasil implementasi M0/M1. Dokumen ini ditulis dari
kode yang ada di repo, bukan salinan dokumen spesifikasi.

## Bentuk aplikasi

Single-module `:app`, offline-first, MVVM/UDF. Logika domain murni Kotlin
tanpa ketergantungan runtime Android (selain abstraksi jam), sehingga
seluruh otak aplikasi teruji di unit test JVM.

```
com.shuuchuu.app
├── core/
│   ├── designsystem/  Token warna Sumi/Washi/OLED, tipografi, shape,
│   │                  spacing, motion, tema, pola getar per fase
│   └── clock/         ClockProvider (monotonic + wall-clock)
├── data/
│   ├── db/            Skema SQLDelight ShuuchuuDatabase.sq (6 tabel)
│   ├── prefs/         SessionPreferencesDataStore (kontrak kunci penuh)
│   └── repository/    DataWipeRepository (Hapus Semua Data)
├── domain/
│   ├── model/         ShuuchuuMode, Preset, ActiveSessionState, RankTier
│   └── engine/        StateMachine, TimerEngine, ExpRankCalculator,
│                      StreakCalculator, EmergencyCodeGenerator
├── di/                Modul Hilt: Database, DataStore, Clock, Random
└── ui/home/           Layar standby placeholder (M0)
```

Package `platform/*` (service, overlay, sensor, receiver, worker) dan
layar-layar penuh menyusul di M2–M4.

## State machine

Enam mode dengan urutan wajib satu blok:

```
STANDBY → FOCUS → OFFLINE_REST ─┬─ (cycle < cyclesPerBlock) → FOCUS
                                └─ (cycle = cyclesPerBlock) → REWARD
REWARD → COOLDOWN → STANDBY
PREPARE_SLEEP masuk dari STANDBY/FOCUS/REWARD saat jadwal tidur tiba,
kembali ke STANDBY saat jam bangun.
OFFLINE_REST → STANDBY hanya via Emergency Exit / hard-timeout.
```

Transisi ilegal ditolak eksplisit sebagai `TransitionResult.Rejected`
beserta alasan, atau melempar `IllegalStateTransitionException` lewat
`requireTransition` — tidak pernah ditelan diam-diam.

## Timer anti-drift

Setiap fase menulis dual anchor secara atomik ke DataStore:

- **Monotonic** (`elapsedRealtime`): sumber kebenaran sisa waktu selama
  proses hidup. Memundurkan jam dinding tidak memanjangkan sesi kunci;
  penyimpangan wall-clock > 5 detik dari monotonic ditandai sebagai
  manipulasi dan diabaikan.
- **Wall-clock** (`currentTimeMillis`): hanya untuk rekonsiliasi setelah
  reboot, ketika monotonic tereset. Fase yang belum berakhir dilanjutkan,
  yang sudah lewat ditutup sebagai selesai/pulih.

Pengaman lain: overtime hanya di FOCUS dengan cap +30 menit lalu dipaksa
ke OFFLINE_REST; hard-timeout failsafe 30 menit untuk OFFLINE_REST/
COOLDOWN dan 10 jam untuk PREPARE_SLEEP (anti soft-brick); FOCUS yang
berakhir sebelum 10 menit tercatat batal dan memberi 0 EXP.

## Data

SQLDelight, 6 tabel: `session_logs` (log per fase), `daily_summaries`
(rollup chart + heatmap), `daily_app_usage` (arsip screen time),
`app_rules` (blocklist/muted), `presets` (seed Anti-Mager/Harian/Blok),
`season_archives`. `verifyMigrations = true` sejak awal.

Penghapusan semua data dipecah per tabel dan dijalankan dalam satu
`transaction { }` repository (SQLDelight tidak mendukung BEGIN/COMMIT di
dalam file `.sq`); preset bawaan dipertahankan.

DataStore Preferences menyimpan status runtime (mode aktif + anchor),
profil gamifikasi, jadwal tidur, dan toggle fitur. Semua toggle fitur OS
default mati (opt-in bertahap).

## Gamifikasi

EXP: FOCUS +10/menit (sesi ≥ 10 menit, cap 360 menit/hari),
OFFLINE_REST bersih +50, COOLDOWN bersih +30, bonus blok utuh +100,
REWARD 0, PREPARE_SLEEP bersih +200 maks 1×/malam. Contoh blok bersih
streak 0%: Anti-Mager 280, Harian 480, Blok 830 EXP. Emergency exit
memotong 50% EXP blok berjalan; EXP tidak pernah negatif.

Streak: hari aktif = ≥ 1 blok utuh atau FOCUS ≥ 20 menit; bonus
+5%/hari beruntun, cap +30% di hari ke-6; satu hari terlewat
mengembalikan bonus ke 0% tanpa menurunkan rank/EXP all-time. Season
90 hari: `season_exp` direset dan diarsipkan, `all_time_exp` utuh.

## Privasi & manifest

`INTERNET` tidak dideklarasikan. Manifest M0/M1 hanya berisi `VIBRATE`
dan blok `<queries>` launcher (pengganti `QUERY_ALL_PACKAGES`). Izin
special access dideklarasikan di M3 bersama service-nya, bukan
sebelumnya.
