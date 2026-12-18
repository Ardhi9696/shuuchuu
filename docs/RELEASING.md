# Merilis Shuuchuu

## Build release di CI

Setiap push ke `main`, job **Release bundle (R8) + merged manifest
guard** membangun `bundleRelease` (R8 minify + shrink resources)
**unsigned** dan memeriksa merged manifest release dengan
`scripts/verify-release-manifest.py` (TC-PV-05). Artifact
`shuuchuu-release-aab-unsigned` tidak bisa diunggah ke Play Store —
itu memang disengaja: keystore tidak pernah masuk repo/CI.

## Membuat keystore (sekali, oleh pemilik)

```bash
keytool -genkeypair -v \
  -keystore ~/shuuchuu-release.jks \
  -alias shuuchuu \
  -keyalg RSA -keysize 2048 -validity 10000
```

> **Backup keystore + password-nya di dua tempat aman terpisah**
> (password manager + media offline). Keystore hilang = tidak bisa
> update aplikasi yang sama di Play Store selamanya (kecuali Play App
> Signing reset lewat dukungan Google). Jangan commit `.jks`,
> password, atau file properties berisi password ke repo mana pun.

## Build bertanda tangan lokal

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
(perilaku CI). `versionCode`/`versionName` ada di
`app/build.gradle.kts` (saat ini 1 / 1.0.0); naikkan `versionCode`
setiap unggahan Play Console.

## Sebelum unggah

1. Checklist perangkat `docs/DEVICE-TEST-CHECKLIST.md` selesai untuk
   P0 (exit criteria Dok. 06 §6.9).
2. Aset & listing Play Store (M6).
3. Simpan mapping file R8
   (`app/build/outputs/mapping/release/mapping.txt`) per versi untuk
   membaca stack trace crash.
