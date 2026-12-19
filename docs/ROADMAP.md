# Roadmap Shuuchuu

## Diparkir (keputusan user berikutnya, bukan 1.0.3)

- Flavor `strictLocal`: AccessibilityService, Device Admin/Owner,
  `QUERY_ALL_PACKAGES`, Shizuku/ADB suspend, lockTask kiosk. Scope
  besar + risiko Play/soft-brick; hanya dikerjakan bila user memilih
  jalur sideload ketat secara eksplisit.
- `USE_FULL_SCREEN_INTENT`: tidak ditambah; floating dijamin Dynamic
  Island overlay + auto-launch.
- Auto-timeout confirm 45–60 detik: ditolak — keputusan user
  2026-12-19, confirm wajib dan ringtone berhenti hanya setelah
  confirm.

## Ide powerful berikutnya (belum dikerjakan)

- Mode ketat: aturan tidak bisa diubah saat sesi aktif.
- Jadwal otomatis (blok fokus terjadwal harian).
- Widget layar utama (mulai preset 1 tap + sisa waktu).
- NFC/QR check-in meja untuk memulai/mengakhiri fokus.
- Laporan mingguan (tren fokus, screen time, streak).
- Suara ambient lokal saat fokus (tanpa internet).
