# Jawaban Formulir Play Console — Shuuchuu v1.0

Semua jawaban di bawah sesuai kode nyata v1.0: tanpa izin `INTERNET`,
tanpa akun cloud (profil lokal opsional nama/email/foto hanya di perangkat, persiapan sync), tanpa iklan/IAP, tanpa SDK analitik/crash/ads, data hanya
di penyimpanan internal perangkat, `allowBackup=false`, notification
listener hanya menghitung jumlah. Bila kode berubah, perbarui file ini
sebelum mengisi konsol.

## App content — ringkasan

| Pertanyaan | Jawaban |
| --- | --- |
| Privacy policy URL | https://ardhi9696.github.io/shuuchuu/privacy.html |
| Ads | **No**, aplikasi tidak berisi iklan |
| App access | **All functionality is available without restrictions** — tanpa akun/login/kredensial; reviewer bisa menguji penuh |
| Target audience | 18+ (dewasa); tidak menargetkan anak, bukan Families |
| News app | No |
| COVID-19 / health | No — bukan aplikasi medis/kesehatan |
| Financial features | None |
| Government app | No |
| Data safety | Lihat di bawah |

## Data Safety form

- **Does your app collect or share any of the required user data
  types?** → **No.**
  Alasan: aplikasi tidak mendeklarasikan izin `INTERNET`, tidak ada
  server, akun, SDK analitik, crash reporting jarak jauh, atau iklan.
  Seluruh data (riwayat sesi, statistik, aturan aplikasi, preferensi)
  hanya tersimpan di penyimpanan internal perangkat dan tidak pernah
  ditransmisikan ke pengembang atau pihak ketiga.
- **Data types collected:** None.
- **Data types shared:** None.
- **Is all user data encrypted in transit?** → Tidak berlaku / tidak
  ada transmisi data. Bila konsol memaksa pilihan, pilih bahwa data
  tidak ditransmisikan (formulir menyembunyikan pertanyaan ini setelah
  jawaban "No" di pertanyaan pertama).
- **Do you provide a way for users to request data deletion?** →
  Tidak ada akun/data server yang bisa diminta penghapusannya.
  Pengguna menghapus sendiri secara permanen lewat **Aturan → Hapus
  Semua Data**, menghapus data aplikasi di Pengaturan Android, atau
  uninstall. Pencadangan cloud dimatikan (`allowBackup=false`).
- **Data deletion URL** (bila diminta): arahkan ke halaman kebijakan
  privasi, bagian Penghapusan data.

Catatan kejujuran untuk pengisi: statistik screen time dan aturan
aplikasi (nama paket + durasi foreground) memang disimpan **lokal**
bila user mengaktifkan Akses Penggunaan — itu bukan "collection"
menurut definisi Data Safety (tidak meninggalkan perangkat), dan
sudah diungkapkan di kebijakan privasi.

## IARC content rating questionnaire

- Kategori: **Utility / Productivity**.
- Kekerasan, konten seksual, bahasa kasar, zat terlarang: **No** semua.
- Judi / perjudian simulasi / hadiah uang nyata: **No**.
- Pembelian dalam aplikasi: **No**.
- Fitur komunikasi antar pengguna / UGC / berbagi lokasi: **No**
  (tidak ada jaringan sama sekali).
- Hasil yang diharapkan: **Everyone / 3+** (atau setara regional).
  Target audience tetap dinyatakan 18+ di App content karena fitur
  pemblokiran aplikasi ditujukan untuk pengguna dewasa yang mengatur
  perangkatnya sendiri.

## Deklarasi foreground service `specialUse`

- **Tipe:** `specialUse`
- **Subtype (persis properti manifest
  `android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE`):**

  > User-started focus timer that keeps a phase countdown, shows a
  > calm full-screen lock overlay during offline rest, and blocks
  > distracting apps the user selected, only while a focus session
  > the user started is running.

- **Kenapa tipe lain tidak cocok:** beban kerja ini adalah timer
  fokus lintas aplikasi berdurasi panjang yang menjaga overlay
  penahan distraksi, menghitung notifikasi tertahan, dan mengeksekusi
  transisi fase siklus yang dimulai eksplisit oleh pengguna. Ini
  bukan pemutaran media, navigasi lokasi, sinkronisasi/transfer data,
  mikrofon, kamera, atau panggilan VoIP, sehingga tidak ada tipe FGS
  standar yang sesuai.
- **Kapan service berjalan:** hanya selama sesi yang dimulai pengguna
  (FOCUS/OFFLINE_REST/REWARD/COOLDOWN/PREPARE_SLEEP), selalu dengan
  notifikasi persisten yang terlihat, dan berhenti total saat kembali
  ke STANDBY. Tidak berjalan di latar belakang tanpa sesi.
- **Dampak bila ditolak reviewer:** tanpa FGS, OEM agresif bisa
  membunuh proses di tengah sesi sehingga overlay dan transisi fase
  tidak andal. Rencana cadangan: (1) ajukan banding dengan video demo
  di bawah; (2) bila tetap ditolak, turunkan ke mode timer dalam
  aplikasi + alarm fase (fitur blokir lintas aplikasi dimatikan) dan
  rilis ulang sebagai versi terbatas — jangan mengganti tipe FGS ke
  tipe yang tidak jujur.

## Deklarasi izin sensitif

Setiap izin diaktifkan opsional bertahap setelah dialog prominent
disclosure di dalam aplikasi; timer dasar berjalan tanpa izin apa pun.

| Izin | Justifikasi untuk reviewer |
| --- | --- |
| `PACKAGE_USAGE_STATS` (Usage Access) | Mendeteksi aplikasi foreground selama sesi aktif untuk mengintersep aplikasi yang **dipilih sendiri oleh pengguna** ke daftar blokir, dan menghitung ringkasan screen time lokal di tab Statistik. Evaluasi 100% di perangkat; tidak ada data yang meninggalkan perangkat (tanpa izin INTERNET). |
| `SYSTEM_ALERT_WINDOW` (Display over other apps) | Menampilkan layar jeda hitam penuh selama fase istirahat/transisi/persiapan tidur dan intersep aplikasi terlarang saat Fokus. Panggilan masuk dan alarm sistem selalu didahulukan; Emergency Exit (tahan 5 detik + kode 36 karakter) selalu tersedia sehingga perangkat tidak pernah terkunci permanen. |
| Notification listener (`BIND_NOTIFICATION_LISTENER_SERVICE`) | Menahan notifikasi pengganggu selama sesi dan menambah **counter integer saja**. Zero content inspection: judul, isi, dan pengirim tidak pernah dibaca, disimpan, atau ditransmisikan. |
| `SCHEDULE_EXACT_ALARM` | Memulai pengingat H-15 dan kunci persiapan tidur tepat pada jam yang dijadwalkan pengguna sendiri. Bila ditolak, fallback alarm inexact; fitur inti tidak bergantung padanya. |
| `POST_PROMOTED_NOTIFICATIONS` | Live Updates Android 16/API 36: chip timer sesi berjalan di status bar (ongoing, user-initiated, time-sensitive). Non-runtime, user dapat mematikannya per aplikasi; di bawah API 36 tidak dipakai. |
| `POST_NOTIFICATIONS` | Notifikasi persisten sesi berjalan (wajib untuk FGS), pengingat persiapan tidur, pengingat soft-cap harian. |
| `ACCESS_NOTIFICATION_POLICY` (opsional) | Mode Jangan Ganggu sementara selama fase istirahat/tidur atas pilihan pengguna; filter sebelumnya disimpan dan dipulihkan persis. |
| `READ_PHONE_STATE` (opsional) | Mendeteksi panggilan masuk agar overlay menyingkir seketika. Nomor telepon tidak dibaca/disimpan. |
| `RECEIVE_BOOT_COMPLETED` | Memulihkan sesi berjalan dan menjadwalkan ulang pengingat tidur setelah reboot. |
| `VIBRATE` | Pola getar penanda perpindahan fase. |
| `WAKE_LOCK` | PARTIAL_WAKE_LOCK ter-timeout maks 30 menit hanya selama mode kunci disiplin ketat (sensor flip + timer). |

Yang **sengaja tidak diminta**: `INTERNET`,
`ACCESS_NETWORK_STATE`, `QUERY_ALL_PACKAGES`, accessibility service,
device admin, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`. Daftar aplikasi
dibaca lewat `<queries>` MAIN/LAUNCHER. CI memeriksa merged manifest
release dan gagal bila izin terlarang menyusup dari library.

## Naskah video demo reviewer (45–60 detik, subtitle EN, tanpa audio)

Rekam layar portrait di HP fisik, subtitle Inggris dibakar ke video
atau caption terpisah. Siapkan dulu: satu aplikasi masuk daftar
blokir (mis. aplikasi media sosial), preset Anti-Mager terpilih.

| Waktu | Visual | Subtitle EN |
| --- | --- | --- |
| 0:00–0:10 | Buka Shuuchuu → tab Aturan → aktifkan Akses Penggunaan; tampilkan dialog prominent disclosure, lalu layar Settings sistem; ulangi cepat untuk Overlay dan Akses Notifikasi. | "Permissions are optional and explained in-app before each system screen." |
| 0:10–0:20 | Beranda → pilih preset Anti-Mager → Mulai Fokus → dialog pre-commitment → Mulai Sekarang. Tarik panel notifikasi: notifikasi persisten sesi terlihat. | "The user starts a focus session; the foreground service shows a persistent notification." |
| 0:20–0:32 | Keluar ke home, buka aplikasi terlarang → intersep overlay hitam muncul → ketuk "Kembali ke Fokus". | "A blocked app is intercepted only during the session the user started." |
| 0:32–0:45 | Tunjukkan fase Istirahat No HP (layar OLED hitam) — boleh pakai preset kustom durasi pendek untuk demo — lalu tahan sudut kanan bawah 5 detik, sheet Emergency Exit + kode 36 karakter tampil; ketik sebagian untuk menunjukkan input manual. | "Emergency Exit is always available: hold 5 seconds, type the 36-character code. The device is never locked permanently." |
| 0:45–0:55 | Simulasikan panggilan masuk (telepon dari HP lain) saat overlay aktif → overlay menyingkir, layar panggilan tampil penuh. | "Incoming calls and alarms always bypass the overlay." |
| 0:55–1:00 | Tab Aturan → gulir ke "Hapus Semua Data" (jangan benar-benar hapus bila data demo masih dipakai). | "All data stays on-device and can be erased anytime. No internet permission." |

Catatan: jangan memalsukan durasi — bila memakai preset kustom pendek
untuk demo, sebutkan di subtitle ("shortened preset for demo").
