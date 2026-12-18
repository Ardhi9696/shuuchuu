# Matriks QA Shuuchuu (M5)

Peta test case Dok. 06 ke bukti yang benar-benar ada. Dokumen spec
menyebut "52 test case", tetapi enumerasinya berisi **53 ID**
(SM 7 + TM 12 + PM 10 + EE 6 + GM 9 + DT 4 + PV 5); semuanya dipetakan
di sini, tidak ada yang disembunyikan.

Status:

- **Otomatis** — lulus unit test JVM di CI (nama test disebut).
- **Audit** — terverifikasi dari kode/CI, belum dijalankan di perangkat.
- **Perangkat** — butuh uji perangkat fisik; langkah persisnya di
  [DEVICE-TEST-CHECKLIST.md](DEVICE-TEST-CHECKLIST.md). Logic
  pendukungnya tetap diuji otomatis bila bisa.

Tidak ada status "lulus perangkat" di dokumen ini: sampai M5 belum ada
uji perangkat fisik/emulator yang dijalankan. Exit criteria Dok. 06
§6.9 (100% P0 lulus di build release) **belum terpenuhi** sampai
checklist perangkat selesai — yang sudah terpenuhi dari §6.9 adalah
TC-PV-05 (merged manifest release bersih, dicek CI tiap push).

## Siklus & state machine

| ID | Pri | Status | Bukti |
|---|---|---|---|
| TC-SM-01 | P0 | Otomatis | `tcSm01_satuSiklusPenuhBerurutan`, `blokPenuhTigaPresetExpPersisSpec` (urutan fase + EXP) |
| TC-SM-02 | P0 | Otomatis | `tcSm02_blokDuaSiklusTidakLoncatKeReward`, urutan Blok di `blokPenuhTigaPresetExpPersisSpec` |
| TC-SM-03 | P0 | Perangkat | Policy: `TC-PM mode kunci menutup semua kecuali pengecualian mutlak`; overlay #000 nyata = checklist D-03 |
| TC-SM-04 | P0 | Audit | Tidak ada tombol +5 di `ActiveSessionScreen` REWARD; state machine menolak perpanjangan REWARD (`ShuuchuuStateMachine`); konfirmasi visual D-04 |
| TC-SM-05 | P1 | Perangkat | `jadwalTidurDariRewardLangsungKunci` + `enterPrepareSleep` STANDBY; alarm H-15 nyata = D-05 |
| TC-SM-06 | P0 | Perangkat | `BR-04 snooze hanya sekali per malam`; prompt 1 menit nyata = D-06 |
| TC-SM-07 | P0 | Perangkat | `BR-05 DND disimpan sebelum kunci dan dipulihkan persis` (keputusan); DND sistem nyata = D-07 |

## Timer & integritas

| ID | Pri | Status | Bukti |
|---|---|---|---|
| TC-TM-01 | P1 | Otomatis | `tcTm01_validasiBatasPresetKustom`, `validasiEditorPresetBr06DanNamaUnik` |
| TC-TM-02 | P0 | Otomatis | `tcTm02_overtimeFocusCap30Menit`, `overtimeCapTigaPuluhMenitPaksaIstirahat` |
| TC-TM-03 | P0 | Otomatis | `tcTm03_rewardTanpaOvertime` |
| TC-TM-04 | P0 | Otomatis | `tcTm04_batalFocusSebelum10Menit`, `batalFocusDiBawahSepuluhMenitNolExp` (was_clean=0, EXP 0, microcopy anti-guilt di dialog) |
| TC-TM-05 | P1 | Otomatis | `tcTm05_focusTepat10MenitSah` |
| TC-TM-06 | P0 | Otomatis | `tcTm06_hardTimeoutRestCooldown30Menit` (engine); pelepasan overlay nyata ikut D-03 |
| TC-TM-07 | P0 | Otomatis | `tcTm07_hardTimeoutPrepareSleep10Jam`, `BR-09 durasi kunci tidur dibatasi 10 jam` |
| TC-TM-08 | P0 | Perangkat | `BR-10 keputusan pemulihan boot`, `pemulihanAnchorSetelahProcessDeathDanReboot`; reboot nyata = D-08 |
| TC-TM-09 | P0 | Perangkat | `br10_rebootSetelahFaseLewatMenutupSesi`; reboot nyata = D-09 |
| TC-TM-10 | P0 | Otomatis | `br11_jamDindingMundurDiabaikan`, `br11_jamDindingMajuTidakMemotongSesi` |
| TC-TM-11 | P0 | Perangkat | Anchor monotonic teruji (TC-TM-10); Doze/screen-off nyata = D-11 |
| TC-TM-12 | P1 | Otomatis | `pemulihanAnchorSetelahProcessDeathDanReboot`; kill proses nyata = D-12 |

## Izin, strict mode, sensor, pengecualian

| ID | Pri | Status | Bukti |
|---|---|---|---|
| TC-PM-01 | P0 | Perangkat | Onboarding "lewati" + timer in-app tanpa izin (audit kode M2/M3); siklus penuh di HP = D-13 |
| TC-PM-02 | P0 | Audit | Dialog disclosure sebelum intent Settings di `PermissionUi.kt` untuk semua izin; alur ketuk nyata = D-14 |
| TC-PM-03 | P0 | Perangkat | `BR-13 BR-18 panggilan aktif selalu menyingkirkan overlay`; telepon nyata = D-15 |
| TC-PM-04 | P0 | Perangkat | Policy overlay kembali saat panggilan selesai; nyata = D-15 |
| TC-PM-05 | P0 | Perangkat | Whitelist alarm di policy; alarm berbunyi nyata = D-16 |
| TC-PM-06 | P0 | Perangkat | Whitelist dialer/darurat di policy; buka dialer darurat nyata = D-17 (tanpa menelepon) |
| TC-PM-07 | P1 | Perangkat | `gerbang keras Focus dan DND sebelum mulai` + deteksi `FLAG_SUSPENDED`; ROM nyata = D-18 |
| TC-PM-08 | P1 | Otomatis | `gerbang keras Focus dan DND sebelum mulai` (tanpa bypass; perangkat tanpa Focus Mode dilaporkan tidak didukung, jalan keluar mematikan toggle); API 26 nyata = D-19 |
| TC-PM-09 | P1 | Perangkat | `BR-15 balik sebelum batas membatalkan grace`; sensor nyata = D-20 |
| TC-PM-10 | P1 | Perangkat | `BR-15 peringatan detik 2 dan 8 lalu hangus detik 10`, `flipGraceHangusMenghapusBonusJedaBersih`; sensor nyata = D-20 |

## Emergency Exit

| ID | Pri | Status | Bukti |
|---|---|---|---|
| TC-EE-01 | P1 | Perangkat | Hold 5 dtk + reset progress di `LockOverlayScreen` (audit); sentuh nyata = D-21 |
| TC-EE-02 | P0 | Perangkat | Kode 36 acak: `kode36KarakterAlfanumerik`; tahan nyata = D-21 |
| TC-EE-03 | P0 | Otomatis | `inputKodeDaruratAntiPaste` (lompatan >1 karakter ditolak); toolbar keyboard nyata = D-22. Batasan jujur: bukan pemblokiran clipboard level OS |
| TC-EE-04 | P1 | Otomatis | `kodeDaruratGrupDanStatusBenar` (35/36, case-sensitive) |
| TC-EE-05 | P0 | Otomatis | `emergencyDiCooldownHarianDuaRatusEmpatPuluh` (480→240, counter +1) |
| TC-EE-06 | P0 | Otomatis | `emergencyPrepareSleepBonusHangus` |

## Gamifikasi

| ID | Pri | Status | Bukti |
|---|---|---|---|
| TC-GM-01 | P0 | Otomatis | `tcGm01_expTigaPresetBawaan`, `blokPenuhTigaPresetExpPersisSpec` (280/480/830) |
| TC-GM-02 | P1 | Otomatis | `tcGm02_bonusPrepareSleepSekaliPerMalam`, `prepareSleepBonusSekaliPerMalam` |
| TC-GM-03 | P1 | Otomatis | `tcGm03_bonusBlokGugurBilaRewardBypass` |
| TC-GM-04 | P0 | Otomatis | `tcGm04_capFocus360MenitPerHari`, `capExpFocusHarianTigaRatusEnamPuluhMenit` |
| TC-GM-05 | P1 | Otomatis | `tcGm05_streakNaikSampaiCap30Persen` |
| TC-GM-06 | P0 | Otomatis | `tcGm06_lewatSehariStreakResetRankTetap` |
| TC-GM-07 | P1 | Otomatis | `tcGm07_ambangSepuluhRank` |
| TC-GM-08 | P1 | Otomatis | `tcGm08_seasonRolloverHariKe90`, `seasonRolloverSembilanPuluhHariMengarsip` |
| TC-GM-09 | P0 | Otomatis | `tcGm09_floorNol` |

## Batas harian, tanggal, privasi

| ID | Pri | Status | Bukti |
|---|---|---|---|
| TC-DT-01 | P1 | Otomatis | `tcDt01_softCap240HanyaBannerTidakMengunci`; tombol Mulai Fokus tidak membaca soft cap (audit `StandbyHomeScreen`) |
| TC-DT-02 | P0 | Otomatis | `tcDt02_prepareSleepLintasTengahMalamSatuTanggalMalam` (22:00→06:00 satu `sleep_night_date`) |
| TC-DT-03 | P0 | Otomatis | `tcDt03_focusMelintasiTengahMalamMilikTanggalMulai` — menemukan & memperbaiki bug atribusi tanggal selesai di M5 |
| TC-DT-04 | P1 | Otomatis | `rollupIdempotentDanSelaraskanStandbyScreen`, `autoSuggestTop7BuangYangSudahDiatur`; worker terjadwal nyata = D-23 |
| TC-PV-01 | P0 | Audit | `TC-PV-01 listener tidak menyentuh konten notifikasi` (source audit: tanpa extras/title/text/PendingIntent); dump DB/Logcat nyata = D-24 |
| TC-PV-02 | P0 | Perangkat | `degradasi tanpa usage access...`, `BR-12 status izin inti dan degradasi`; cabut izin nyata = D-25 |
| TC-PV-03 | P0 | Otomatis | `wipeMembersihkanEnamTabelDanDataStore`, `wipeMengosongkanDataTapiMempertahankanPresetBawaan` |
| TC-PV-04 | P1 | Perangkat | `TimeZoneChangeReceiver` menjadwalkan ulang (audit); ganti zona nyata = D-26 |
| TC-PV-05 | P0 | Otomatis | CI job release (android.yml + release.yml): `scripts/verify-release-manifest.py` atas merged manifest bundle R8 gagal bila izin terlarang/tidak terdokumentasi masuk dari library; `izin terlarang v1 tidak dideklarasikan` melarang deklarasi di source (tag `tools:node="remove"` hanya dipertahankan untuk ACCESS_NETWORK_STATE dari WorkManager; empat izin lain dilepas 1.0.1 karena warning manifest merger) |

## Non-fungsional (Dok. 06 §6.8)

| Aspek | Status M5 |
|---|---|
| Cold start < 1,5 dtk | Audit: `Application.onCreate` hanya kanal notifikasi; enqueue WorkManager + DataStore + alarm dipindah ke latar belakang (M5). Pengukuran nyata = D-27 |
| Query heatmap 365 < 50 ms | `heatmap365BarisQueryBenarDanCepat`: 365 baris benar, batas JVM longgar < 1 dtk anti-flaky (bukan klaim 50 ms); perangkat nyata = D-28 |
| Service bersih di STANDBY | Audit: service `stopSelf` saat STANDBY, receiver/sensor/overlay dilepas berpasangan di `onDestroy`; `dumpsys` nyata = D-29 |
| Baterai | Belum diukur; checklist D-30 |
| OLED #000000, tanpa `FLAG_KEEP_SCREEN_ON` | `overlay tanpa FLAG_KEEP_SCREEN_ON` + token `OledBlack`; piksel fisik = D-31 |
| Aksesibilitas | Kontras teks utama Sumi/Washi/OLED ≥ 4,5:1 teruji `pasanganTeksUtamaSumiWashiOledMemenuhiWcagAa` (LockTextMuted diperbaiki 3,30→5,06:1 di M5). Cincin lock adalah grafik besar: rest 4,01:1, cooldown 3,35:1 (≥3:1 non-teks), sleep 2,56:1 dicatat sebagai known issue visual redup disengaja. Touch target: komponen Material3 menegakkan minimum 48dp; CTA 52–56dp (`heightIn` agar font 2,0× tidak memotong); kartu preset & hold darurat 72dp > 48dp; glyph stepper/tab punya `contentDescription` Indonesia. TalkBack + font 1,5–2,0× nyata = D-32 |

## Ringkasan

- Otomatis: 31 TC. Audit: 3 TC (SM-04, PM-02, PV-01).
  Perangkat: 19 TC butuh checklist fisik (logic pendukungnya teruji
  otomatis sejauh bisa). Total 53 ID terpetakan.
- Temuan M5 yang diperbaiki: atribusi tanggal fase lintas tengah
  malam (TC-DT-03), kontras `LockTextMuted`, tinggi tombol tetap →
  `heightIn`, cold-start enqueue WorkManager di main thread, soft-cap
  terpusat di `StatsLogic`.
- `allowBackup=false` dipertahankan: data screen time/sesi sensitif
  tidak boleh ikut cloud backup; ditambah `dataExtractionRules`
  mengecualikan semua domain sebagai lapis kedua.

| Alarm transisi (user 2026-12-18) | P0 | Otomatis + Perangkat | `PhaseAlarmPolicyTest` (transisi otomatis vs manual, jendela 60 dtk), `jendelaKeputusanFokusHabisOtomatisIstirahat`, `pilihOkeIstirahatDanOvertimeSebelumJendelaHabis`; bunyi/heads-up nyata = D-33…D-36 |
