# Rencana Screenshot Play Store — 7 layar, ID + EN

Screenshot **belum dibuat**: screenshot jujur hanya bisa diambil dari
aplikasi nyata di perangkat fisik (atau emulator dengan build yang
sama). File ini adalah daftar persisnya agar pengambilan di HP tinggal
mengikuti urutan. Jangan mengganti screenshot dengan mockup/desain
yang menyamar sebagai tangkapan layar asli.

## Ketentuan teknis

- Portrait 9:16 (atau rasio layar HP apa adanya), PNG/JPEG, sisi
  terpanjang maks 3840 px, minimal 320 px — ikuti syarat yang tampil
  di Play Console saat unggah.
- 7 screenshot untuk listing ID dan 7 untuk listing EN (bahasa UI
  aplikasi saat ini Bahasa Indonesia; untuk EN, caption Inggris di
  bawah gambar sudah cukup untuk v1.0, atau tunggu lokalisasi UI).
  Play Console menerima screenshot per bahasa; minimal 2, disarankan
  4–8.
- Tema Sumi (gelap) sebagai utama; screenshot 7 boleh Washi (terang)
  untuk menunjukkan dua tema.
- Data contoh harus realistis dan milik sendiri: jangan tampilkan
  nama aplikasi pribadi yang sensitif di daftar blokir/statistik —
  pakai aplikasi umum (mis. media sosial, video) atau bersihkan dulu.
- Caption adalah teks promosi di bawah/atas gambar bila memakai
  bingkai; Play Store tidak mewajibkan caption. Bila tanpa bingkai,
  caption dipakai sebagai alt text/deskripsi aksesibilitas.

## Daftar 7 screenshot

| # | Layar | Persiapan data/contoh | Caption ID | Caption EN |
| --- | --- | --- | --- | --- |
| 1 | Beranda (StandbyHome) | Rank Elite, streak 4 hari, target hari ini 30/60 menit, preset Harian terpilih | Belajar dulu. Jeda offline. Baru hadiah. | Focus first. Rest offline. Then the reward. |
| 2 | Sesi Aktif — Fokus | Preset Blok siklus 1/2, sisa ±24:58, cincin vermilion | Fokus fleksibel, overtime sampai +30 menit. | Flexible focus, overtime up to +30 minutes. |
| 3 | Layar Kunci — Istirahat No HP | Fase OFFLINE_REST, layar OLED hitam, sisa ±04:15, instruksi mikro tenang | Istirahat No HP di layar hitam tenang. | Screen-free rest on a calm black screen. |
| 4 | Sesi Aktif — Reward | Fase REWARD cincin Kin, sisa ±08:12, counter notifikasi tertahan tampil bila >0 | Hadiah terjadwal, tidak bisa diperpanjang. | A scheduled reward that cannot be extended. |
| 5 | Statistik — Tahunan | Heatmap 365 hari terisi sebagian realistis (pakai data pemakaian sendiri beberapa minggu, atau data uji dari build debug — jangan karang angka di build rilis) | Pantau konsistensi setahun tanpa rasa bersalah. | Track a year of consistency, guilt-free. |
| 6 | Rank & Musim | Tier aktif + progress ke tier berikut, countdown season, streak + bonus % | 10 tier permanen — rank tidak pernah turun. | 10 permanent tiers — your rank never demotes. |
| 7 | Aturan & Pengaturan | Status izin, bagian Data & Privasi + tombol Hapus Semua Data terlihat (tema Washi boleh di sini) | 100% offline. Tanpa iklan. Nol pembacaan data. | 100% offline. No ads. Zero data reading. |

## Langkah mengambil di HP

1. Pasang build release bertanda tangan (lihat
   `docs/RELEASING.md`) atau APK dari internal testing — bukan build
   debug dengan data karangan.
2. Selesaikan onboarding, aktifkan izin yang diperlukan untuk layar
   3–4, dan jalankan minimal satu siklus Anti-Mager penuh agar data
   Beranda/Statistik/Rank tidak kosong.
3. Atur tema Sumi, kecerahan nyaman, sembunyikan notifikasi pribadi
   (mode Jangan Ganggu) agar status bar bersih.
4. Ambil screenshot per daftar di atas (tombol Power + Volume Turun).
   Untuk layar kunci OLED, ambil saat fase berjalan; jangan memakai
   Emergency Exit untuk keluar hanya demi screenshot — biarkan fase
   selesai atau selesaikan blok dengan benar.
5. Periksa tiap gambar: tidak ada nama/nomor pribadi, jam dan angka
   masuk akal, teks tidak terpotong.
6. Simpan sebagai `store/screenshots/id-1-beranda.png` …
   `id-7-aturan.png` (dan `en-*.png` bila UI sudah dilokalkan), lalu
   unggah ke Play Console sesuai urutan tabel.
