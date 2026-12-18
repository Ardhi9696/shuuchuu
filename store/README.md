# Kit Play Store Shuuchuu (M6)

Semua yang dibutuhkan untuk mengisi Play Console, kecuali yang hanya
bisa dilakukan pemilik akun/perangkat (lihat `ROLLOUT-CHECKLIST.md`).

| File | Isi |
| --- | --- |
| `privacy-policy-id.md` / `privacy-policy-en.md` | Kebijakan privasi ID + EN sesuai kode nyata |
| `site/privacy.html` | Versi HTML statis satu halaman (ID+EN, tanpa JS/tracker/font eksternal) |
| `listing-id.md` / `listing-en.md` | Judul, deskripsi singkat & lengkap (batas karakter terhitung) |
| `check-listing.py` | Verifikasi batas karakter listing |
| `play-console-answers.md` | Data Safety, IARC, Ads, target audience, deklarasi FGS `specialUse` + izin sensitif, naskah video demo |
| `assets/icon-512.png` | Ikon Play Store 512×512 |
| `assets/feature-graphic-1024x500.png` | Feature graphic 1024×500 |
| `generate-assets.py` | Pembuat kedua aset di atas (hanko vermilion + kanji 集中) |
| `SCREENSHOTS.md` | Daftar 7 screenshot ID+EN + langkah ambil di HP |
| `ROLLOUT-CHECKLIST.md` | Urutan langkah pemilik sampai production 100% |

## Kebijakan privasi: sudah live

Halaman privasi diterbitkan lewat **GitHub Pages** dari branch
`gh-pages` repo ini, yang isinya hanya `index.html` + `privacy.html`
(tidak mengekspos apa pun selain halaman itu; repo memang publik).

- URL kebijakan privasi (untuk Play Console):
  **https://ardhi9696.github.io/shuuchuu/privacy.html**
- Terverifikasi live 18 Desember 2026 (HTTP 200, isi sesuai
  `site/privacy.html`).

> ⚠️ **Sebelum submit ke Play Console:** ganti placeholder
> `[ISI EMAIL DEVELOPER …]` dengan email dukungan asli di
> `privacy-policy-id.md`, `privacy-policy-en.md`, `site/privacy.html`,
> dan kedua listing — lalu terbitkan ulang halaman (di bawah).
> Halaman yang sekarang live masih memuat placeholder itu.

### Menerbitkan ulang setelah mengubah privacy.html

Branch `gh-pages` adalah branch yatim berisi dua file. Cara paling
sederhana memperbaruinya:

```bash
git worktree add /tmp/shuuchuu-pages gh-pages
cp store/site/privacy.html /tmp/shuuchuu-pages/privacy.html
cd /tmp/shuuchuu-pages
git add privacy.html
git commit -m "Perbarui kebijakan privasi"
git push origin gh-pages
cd - && git worktree remove /tmp/shuuchuu-pages
```

Tunggu ±1 menit, lalu verifikasi:
`curl -sI https://ardhi9696.github.io/shuuchuu/privacy.html`
harus `200`. Bila suatu saat pindah ke domain sendiri, arahkan domain
itu ke halaman yang sama dan perbarui URL di listing +
`play-console-answers.md` + Play Console.

Catatan pengaktifan: Pages aktif otomatis dari branch `gh-pages`
(status `built`); API `POST /repos/{owner}/{repo}/pages` menolak token
yang dipakai di sini (403), tetapi tidak diperlukan karena situsnya
sudah terbangun. Bila Pages suatu saat nonaktif, aktifkan manual:
GitHub repo → Settings → Pages → Source: Deploy from a branch →
Branch `gh-pages` / `(root)` → Save.

## Aset grafis

`python3 store/generate-assets.py` membuat ulang ikon 512×512 dan
feature graphic 1024×500 dari token warna aplikasi (Sumi `#12100E`,
Torii Vermilion `#E34224`, Kin `#E8B24C`), font Plus Jakarta Sans yang
dibundel repo, dan kanji 集中 dari Noto Serif CJK JP Bold sistem.
Ikon launcher aplikasi memakai desain hanko yang sama sebagai vector
adaptive icon (`app/src/main/res/drawable/ic_launcher_foreground.xml`).
