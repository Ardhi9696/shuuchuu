# Merilis Shuuchuu

## Dua jalur build release

1. **CI biasa** (`android.yml`, setiap push ke `main`): job **Release
   bundle (R8) + merged manifest guard** membangun `bundleRelease`
   **unsigned** dan memeriksa merged manifest release dengan
   `scripts/verify-release-manifest.py` (TC-PV-05). Artifact
   `shuuchuu-release-aab-unsigned` tidak bisa diunggah ke Play Store —
   itu memang disengaja, untuk verifikasi R8/manifest saja.
2. **Release bertanda tangan** (`release.yml`, manual): menghasilkan
   AAB + APK release yang ditandatangani keystore pemilik, siap
   diunggah ke Play Console / diuji di perangkat. Keystore tidak
   pernah masuk repo; ia hidup sebagai GitHub Actions secret dan
   hanya di-decode ke folder sementara runner selama job berjalan,
   lalu dihapus.

## Membuat keystore (sekali, oleh pemilik)

Di perangkat yang memiliki JDK (`keytool`):

```bash
keytool -genkeypair -v \
  -keystore shuuchuu-release.jks \
  -alias shuuchuu \
  -keyalg RSA -keysize 2048 -validity 10000
```

Isi password keystore dan password key saat diminta (boleh sama).
Catat alias-nya (`shuuchuu`).

> **Backup keystore + password-nya di dua tempat aman terpisah**
> (password manager + media offline). Jangan commit `.jks`,
> password, atau hasil base64-nya ke repo mana pun, dan jangan
> tempel nilainya ke chat.
>
> Dengan **Play App Signing** aktif (default untuk aplikasi baru),
> keystore ini adalah **upload key**: Google memegang kunci
> penandatangan akhir, dan upload key yang hilang masih bisa
> di-reset lewat dukungan Google. Tetap backup — reset itu proses
> manual yang memakan waktu.

## Mengisi GitHub Actions secrets (sekali)

Encode keystore menjadi base64 satu baris:

```bash
# Linux
base64 -w 0 shuuchuu-release.jks

# macOS
base64 -i shuuchuu-release.jks | tr -d '\n'
```

```powershell
# Windows PowerShell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("shuuchuu-release.jks"))
```

Lalu di repo GitHub: **Settings → Secrets and variables → Actions →
New repository secret**, buat empat secret persis dengan nama ini:

| Secret | Isi |
| --- | --- |
| `SHUUCHUU_KEYSTORE_BASE64` | hasil base64 keystore (satu baris) |
| `SHUUCHUU_KEYSTORE_PASSWORD` | password keystore |
| `SHUUCHUU_KEY_ALIAS` | alias key, mis. `shuuchuu` |
| `SHUUCHUU_KEY_PASSWORD` | password key |

Secret tidak bisa dibaca kembali dari GitHub setelah disimpan —
itu normal. Repo publik aman: secret hanya tersedia untuk workflow
di repo ini, dan `release.yml` hanya berjalan manual dari branch
`main` (bukan push/PR/fork).

## Kebijakan versi setiap update

Setiap update yang dirilis (APK/AAB baru untuk pengguna atau Play
Console) **wajib** disertai kenaikan versi dan catatan fix:

- `versionCode` naik **+1** setiap rilis (1 → 2 → 3 → ...).
  **Jangan pernah merilis dua build berbeda dengan `versionCode`
  yang sama.**
- `versionName` naik patch untuk fix (`1.0.0` → `1.0.1` → ...),
  minor untuk fitur besar (`1.1.0`).
- Catatan fix ditulis di pesan commit dan catatan rilis
  (GitHub Release / Play Console) — apa yang diperbaiki sejak
  versi sebelumnya, bukan sekadar "update".

Rilis pertama adalah `1.0.0` / `versionCode 1`.

## Menjalankan build release bertanda tangan

1. Naikkan `versionCode` +1 dan `versionName` sesuai kebijakan di
   atas di `app/build.gradle.kts`, commit + push ke `main`.
   **Setiap unggahan ke Play Console wajib `versionCode` baru yang
   lebih besar.**
2. Di GitHub: tab **Actions → Release (signed) → Run workflow**,
   branch `main`, lalu **Run workflow**.
3. Workflow menjalankan unit test, `bundleRelease` +
   `assembleRelease` bertanda tangan, verifikasi merged manifest
   (TC-PV-05), dan verifikasi tanda tangan APK (`apksigner`) +
   AAB (`jarsigner`). Bila ada secret kosong, job gagal cepat
   dengan menyebut nama secret yang belum diisi.
4. Unduh artifact `shuuchuu-release-<versionName>-<versionCode>`
   dari halaman run. Isinya:
   - `Shuuchuu-<versionName>-<versionCode>.aab` — unggah ke Play
     Console.
   - `Shuuchuu-<versionName>-<versionCode>.apk` — APK rilis untuk
     uji di perangkat (tanda tangannya berbeda dari APK debug,
     jadi uninstall dulu versi debug sebelum install ini).
   - `mapping-<versionName>-<versionCode>.txt` — mapping R8;
     simpan per versi untuk membaca stack trace crash.

## Build bertanda tangan lokal (alternatif)

Isi `~/.gradle/gradle.properties` (di luar repo) atau environment:

```properties
SHUUCHUU_KEYSTORE_PATH=/path/ke/shuuchuu-release.jks
SHUUCHUU_KEYSTORE_PASSWORD=...
SHUUCHUU_KEY_ALIAS=shuuchuu
SHUUCHUU_KEY_PASSWORD=...
```

Lalu:

```bash
./gradlew bundleRelease   # AAB untuk Play Console
./gradlew assembleRelease # APK untuk uji perangkat
```

Tanpa keempat nilai itu build release tetap jalan sebagai unsigned
(perilaku CI biasa).

## Sebelum unggah

1. Checklist perangkat `docs/DEVICE-TEST-CHECKLIST.md` selesai untuk
   P0 (exit criteria Dok. 06 §6.9).
2. Aset & listing Play Store (M6), termasuk email dukungan asli
   menggantikan placeholder di privacy policy.
3. Simpan mapping file R8 per versi (sudah termasuk di artifact
   release).
