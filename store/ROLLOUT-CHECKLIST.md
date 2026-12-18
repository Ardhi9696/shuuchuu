# Checklist Rilis & Rollout — langkah pemilik, berurutan

Bagian yang bisa dikerjakan dari repo sudah selesai (kit di folder
`store/`). Sisanya adalah langkah pemilik perangkat/akun, urutannya
persis seperti di bawah. Jangan melompat: tiap tahap adalah gerbang
tahap berikutnya.

## 0. Isi placeholder dulu

- [ ] Ganti `[ISI EMAIL DEVELOPER]` di `store/privacy-policy-id.md`,
      `store/privacy-policy-en.md`, `store/site/privacy.html`, dan
      kedua listing dengan email dukungan yang benar-benar dipantau.
- [ ] Kebijakan privasi sudah live di
      https://ardhi9696.github.io/shuuchuu/privacy.html (GitHub Pages,
      branch `gh-pages`). Setelah mengganti placeholder email di
      `store/site/privacy.html`, terbitkan ulang mengikuti langkah di
      `store/README.md` dan verifikasi URL-nya `200` sebelum submit.

## 1. Checklist perangkat fisik (gerbang kualitas)

- [ ] Jalankan `docs/DEVICE-TEST-CHECKLIST.md` sampai selesai untuk
      item P0 (exit criteria QA). Catat hasil per item; bug P0
      diperbaiki dan diuji ulang sebelum lanjut.
- [ ] Uji minimal di HP utama + satu HP OEM lain bila ada (overlay,
      flip phone, dan pembunuhan service sangat tergantung OEM).

## 2. Keystore & build bertanda tangan

- [ ] Buat release keystore sekali dan backup di dua tempat aman
      terpisah — perintah dan peringatan persis di `docs/RELEASING.md`.
- [ ] Aktifkan **Play App Signing** saat membuat aplikasi di Play
      Console (Google memegang app signing key; keystore lokalmu
      adalah upload key).
- [ ] Isi properti signing lokal di luar repo, lalu
      `./gradlew bundleRelease` untuk AAB unggahan dan
      `./gradlew assembleRelease` untuk uji perangkat.
- [ ] Simpan `mapping.txt` R8 versi ini untuk membaca stack trace.
- [ ] Naikkan `versionCode` setiap unggahan berikutnya
      (`app/build.gradle.kts`).

## 3. Siapkan listing di Play Console

- [ ] Buat aplikasi: nama dari `store/listing-id.md`, bahasa default
      Bahasa Indonesia, kategori Productivity, gratis.
- [ ] Isi listing ID + EN (judul/singkat/lengkap dari file listing;
      batas karakter sudah terhitung), unggah
      `store/assets/icon-512.png` dan
      `store/assets/feature-graphic-1024x500.png`.
- [ ] Ambil dan unggah 7 screenshot mengikuti `store/SCREENSHOTS.md`.
- [ ] Isi App content dari `store/play-console-answers.md`: Data
      Safety (No), IARC, Ads = No, target audience 18+, app access
      tanpa restriksi, deklarasi FGS `specialUse` + izin sensitif.
- [ ] Rekam video demo reviewer 45–60 detik sesuai naskah di
      `store/play-console-answers.md`, unggah/tautkan di deklarasi
      foreground service.

## 4. Internal testing

- [ ] Unggah AAB ke track **Internal testing**, tambahkan email
      penguji sendiri, pasang dari tautan Play (bukan sideload) di HP
      utama.
- [ ] Ulangi smoke test: onboarding, satu siklus Anti-Mager penuh,
      intersep aplikasi terlarang, Emergency Exit, panggilan masuk
      saat overlay, Hapus Semua Data.
- [ ] Perbaiki temuan, naikkan `versionCode`, unggah ulang sampai
      bersih.

## 5. Closed testing

- [ ] Pindah ke track **Closed testing**. Syarat jumlah tester dan
      durasi minimum **berubah-ubah menurut jenis akun developer**
      (akun personal baru umumnya wajib memenuhi syarat tester/durasi
      sebelum boleh production) — baca syarat yang tampil di Play
      Console akunmu dan penuhi persis itu; jangan mengandalkan angka
      dari blog.
- [ ] Rekrut tester yang benar-benar memakai (keluarga/komunitas),
      kumpulkan masukan, pantau crash/ANR di Android Vitals selama
      masa closed test.
- [ ] Ajukan akses production dari konsol bila diminta, jawab jujur
      berdasarkan pengalaman closed test.

## 6. Production staged rollout

- [ ] Rilis bertahap **10% → 25% → 50% → 100%**, jeda 24–48 jam antar
      gelombang.
- [ ] Pantau **Android Vitals** tiap hari selama minimal 7 hari
      pertama: crash rate, ANR rate, dan ulasan pengguna. Perhatikan
      khusus keluhan overlay/izin di OEM tertentu.
- [ ] **Halt/rollback:** bila crash/ANR melonjak atau bug pengunci
      layar ditemukan, hentikan rollout dari Play Console
      (Halt rollout), perbaiki, naikkan `versionCode`, dan ulangi dari
      gelombang kecil. Pengguna yang sudah menerima versi bermasalah
      hanya bisa diperbaiki lewat update — tidak ada downgrade —
      jadi gelombang awal kecil adalah asuransinya.
- [ ] Setelah 100% dan Vitals stabil 7 hari, rilis dinyatakan
      selesai; catat versi, tanggal, dan temuan di
      `docs/MILESTONE-STATUS.md`.

## Catatan penolakan reviewer yang paling mungkin

1. Deklarasi FGS `specialUse` kurang meyakinkan → lengkapi video demo
   dan justifikasi persis `store/play-console-answers.md`; banding
   dengan menunjuk sifat user-started + notifikasi persisten.
2. Izin overlay/usage access dipertanyakan → tunjuk prominent
   disclosure in-app, sifat opsional, dan Emergency Exit di video.
3. Kebijakan privasi tidak bisa diakses/email placeholder → pastikan
   langkah 0 benar-benar live sebelum submit.
