# Kebijakan Privasi Shuuchuu （集中）

**Tanggal berlaku:** 18 Desember 2026
**Aplikasi:** Shuuchuu (`com.shuuchuu.app`) untuk Android
**Pengembang:** Ardhi Imron Sholihin
**Kontak privasi:** [ISI EMAIL DEVELOPER DI SINI — wajib diganti sebelum publikasi]

## Ringkasan

Shuuchuu adalah timer fokus yang berjalan sepenuhnya di perangkat
Anda. Aplikasi ini **tidak memiliki izin akses internet**
(`android.permission.INTERNET` tidak dideklarasikan), tidak memiliki
server, tidak meminta akun cloud, tidak menampilkan iklan, dan tidak
menyertakan SDK analitik, pelacakan, atau laporan kerusakan pihak
ketiga. Kami tidak mengumpulkan, mengirim, menjual, atau membagikan
data pribadi apa pun — karena secara teknis aplikasi ini tidak bisa
mengirim data ke mana pun.

## Data yang disimpan di perangkat Anda

Agar siklus fokus dan statistiknya bekerja, Shuuchuu menyimpan data
berikut **hanya di penyimpanan internal aplikasi di perangkat Anda**:

- Riwayat sesi fokus (mode fase, waktu mulai/selesai, durasi, status
  bersih/batal, EXP yang diperoleh).
- Ringkasan harian (menit fokus, jumlah blok, streak, EXP).
- Ringkasan pemakaian aplikasi harian berupa nama paket aplikasi dan
  total durasi tampil di layar depan, untuk statistik screen time dan
  saran daftar blokir. Ini hanya dibuat bila Anda mengaktifkan Akses
  Penggunaan.
- Aturan per aplikasi yang Anda pilih sendiri (diblokir / notifikasi
  ditahan / pengecualian).
- Preset durasi, jadwal persiapan tidur, tema, dan preferensi lain.
- Log crash terakhir (waktu, versi aplikasi, dan stack trace teknis)
  bila aplikasi mengalami kerusakan, disimpan hanya di perangkat agar
  Anda dapat menyalin/membagikannya sendiri dari menu Status Izin.
  Log ini tidak dikirim otomatis ke mana pun.
- Jumlah (angka) notifikasi yang ditahan selama sesi. Isi notifikasi
  tidak pernah dibaca atau disimpan (lihat di bawah).
- Profil akun lokal opsional yang Anda buat sendiri di menu
  Aturan → Akun: nama tampilan, alamat email, dan foto profil pilihan
  Anda (disalin ke penyimpanan internal aplikasi). Profil ini adalah
  persiapan fitur sinkronisasi di masa depan; saat ini profil hanya
  tersimpan di perangkat, tidak ada kata sandi, dan tidak ada data
  profil yang dikirim ke mana pun.

Data ini tidak pernah meninggalkan perangkat. Pencadangan cloud
Android untuk aplikasi ini dimatikan (`allowBackup=false`), sehingga
data Shuuchuu tidak ikut terunggah ke cadangan Google Drive Anda.

## Izin perangkat dan alasannya

Semua izin bersifat opsional dan diaktifkan bertahap oleh Anda
setelah penjelasan di dalam aplikasi. Timer dasar tetap berjalan
tanpa izin apa pun. Setiap izin hanya dipakai di perangkat:

- **Akses Penggunaan** (`PACKAGE_USAGE_STATS`) — mendeteksi aplikasi
  yang sedang tampil di layar depan selama sesi aktif, agar aplikasi
  yang Anda masukkan daftar blokir bisa diintersep, dan untuk
  menghitung ringkasan screen time di tab Statistik.
- **Tampil di Atas Aplikasi Lain** (`SYSTEM_ALERT_WINDOW`) —
  menampilkan layar jeda hitam penuh selama fase Istirahat No HP,
  Transisi, dan Persiapan Tidur, serta intersep saat aplikasi
  terlarang dibuka di fase Fokus. Panggilan telepon masuk dan alarm
  sistem selalu didahulukan dan tidak pernah terhalang.
- **Akses Notifikasi** (notification listener) — menahan notifikasi
  pengganggu selama sesi dan menghitung **jumlahnya saja**.
  Shuuchuu tidak membaca, mencatat, atau menyimpan judul, isi pesan,
  maupun pengirim notifikasi.
- **Notifikasi** (`POST_NOTIFICATIONS`) — notifikasi sesi yang sedang berjalan, alarm transisi fase,
- **Live Updates** (`POST_PROMOTED_NOTIFICATIONS`, Android 16+) — menampilkan chip timer sesi di status bar; dapat dimatikan per aplikasi di pengaturan sistem.
  pengingat persiapan tidur, dan pengingat batas fokus
  harian.
- **Alarm Tepat Waktu** (`SCHEDULE_EXACT_ALARM`) — memulai pengingat
  dan kunci persiapan tidur tepat pada jam yang Anda jadwalkan. Bila
  ditolak, aplikasi memakai alarm tidak tepat sebagai cadangan.
- **Jangan Ganggu** (`ACCESS_NOTIFICATION_POLICY`, opsional) —
  menyenyapkan perangkat selama fase istirahat/tidur bila Anda
  mengaktifkannya, lalu memulihkan pengaturan sebelumnya persis
  seperti semula.
- **Status Telepon** (`READ_PHONE_STATE`, opsional) — mendeteksi
  panggilan masuk agar layar kunci otomatis menyingkir. Nomor
  telepon tidak dibaca atau disimpan.
- **Mulai Saat Boot** (`RECEIVE_BOOT_COMPLETED`) — memulihkan sesi
  yang sedang berjalan dan menjadwalkan ulang pengingat tidur
  setelah perangkat dinyalakan ulang.
- **Getar** (`VIBRATE`) — pola getar penanda perpindahan fase.
- **Wake lock** (`WAKE_LOCK`) — menjaga sensor flip/timer mode kunci disiplin ketat tetap berjalan, ter-timeout maks 30 menit.
- **Foreground service** — menjaga hitung mundur fase dan layar
  kunci tetap berjalan selama sesi yang Anda mulai sendiri, dengan
  notifikasi persisten yang selalu terlihat.

Shuuchuu tidak menggunakan layanan aksesibilitas, tidak menjadi
administrator perangkat, dan tidak meminta akses ke seluruh daftar
aplikasi terpasang (`QUERY_ALL_PACKAGES`).

## Penghapusan data

Anda memegang kendali penuh:

- Menu **Aturan → Data & Privasi → Hapus Semua Data** menghapus
  seluruh riwayat sesi, statistik, aturan aplikasi, preset kustom,
  profil akun lokal beserta fotonya, dan preferensi secara permanen
  dari perangkat.
- Menghapus data aplikasi lewat Pengaturan Android, atau mencopot
  (uninstall) Shuuchuu, juga menghapus semuanya.

Karena tidak ada akun cloud dan tidak ada server, tidak ada data yang perlu
diminta penghapusannya kepada kami.

## Anak-anak

Shuuchuu adalah aplikasi produktivitas untuk pengguna umum dan tidak
ditujukan khusus untuk anak di bawah 13 tahun. Karena aplikasi ini
tidak mengumpulkan data apa pun dari siapa pun, tidak ada data anak
yang dikumpulkan, diproses, atau disimpan.

## Perubahan kebijakan

Bila versi mendatang menambah fitur yang mengubah cara data
ditangani, kebijakan ini akan diperbarui di halaman yang sama dengan
tanggal berlaku baru sebelum fitur itu dirilis.

## Kontak

Pertanyaan seputar privasi: [ISI EMAIL DEVELOPER DI SINI].
