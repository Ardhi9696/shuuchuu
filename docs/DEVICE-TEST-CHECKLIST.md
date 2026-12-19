# Checklist Uji Perangkat Fisik Shuuchuu

Jalankan di HP Android nyata (idealnya 1 stock + 1 OEM agresif
Xiaomi/Samsung/Oppo + layar OLED bila ada). Catat model, versi
Android, dan hasil tiap baris. Build yang diuji: APK/AAB release
(R8) dari CI atau build lokal bertanda tangan (docs/RELEASING.md).
Jangan menelepon nomor darurat sungguhan untuk D-17.

## Langkah 0 — Install sideload (APK debug)

1. Bila Play Protect memblokir: tap **Detail selengkapnya / More
   details** → **Tetap install / Install anyway**.
2. Toggle **Usage Access** dan **Notification Access** akan abu-abu
   bertuliskan "Controlled by Restricted Setting" — ini gerbang
   Android untuk aplikasi sideload, bukan bug. Buka **Pengaturan >
   Aplikasi > Shuuchuu > menu ⋮ (kanan atas) > Izinkan pengaturan
   terbatas / Allow restricted settings**, konfirmasi PIN/pola bila
   diminta, lalu kembali ke Shuuchuu dan aktifkan kedua izin itu.
   Panduan yang sama tampil di slide izin onboarding, tab Aturan,
   dan dialog disclosure kedua izin, lengkap dengan tombol pintas
   **Buka Info Aplikasi**.
3. Izin lain (overlay, alarm tepat waktu, DND, notifikasi, telepon)
   tidak kena gerbang ini.

| ID | TC | Langkah | Hasil diharapkan |
|---|---|---|---|
| D-03 | SM-03, TM-06 | Aktifkan 3 izin inti. Mulai Anti-Mager, masuk OFFLINE_REST, tekan Home & buka aplikasi lain. Ulangi di COOLDOWN dan Prepare Sleep manual | Overlay hitam #000 menutup aplikasi lain di 3 mode; timer tetap jalan; selesai fase overlay lepas sendiri |
| D-04 | SM-04 | Masuk REWARD, periksa semua tombol/dialog/drawer notifikasi | Tidak ada "+5 menit"; hanya "Selesai & Masuk Transisi" |
| D-05 | SM-05 | Atur jadwal tidur 17 menit ke depan saat STANDBY; ulangi saat REWARD | Notifikasi pengingat H-15 muncul; tepat waktu masuk PREPARE_SLEEP |
| D-06 | SM-06 | Jadwalkan tidur tiba saat FOCUS berjalan; pilih Snooze; tunggu 10 menit | Prompt tampil; snooze menggeser 10 menit; setelahnya wajib masuk PREPARE_SLEEP tanpa opsi snooze lagi |
| D-07 | SM-07 | Set DND sistem Priority, jalankan COOLDOWN sampai selesai; ulangi dengan DND All | Filter DND kembali persis seperti sebelum sesi |
| D-08 | TM-08 | Mulai OFFLINE_REST (preset kustom rest 10 mnt), reboot di menit ke-2 | Setelah boot, overlay + timer pulih dengan sisa waktu benar |
| D-09 | TM-09 | Mulai rest 3 menit, matikan HP 5 menit, nyalakan | STANDBY bersih, tidak ada overlay tertinggal, DND pulih |
| D-11 | TM-11 | FOCUS 20 menit, matikan layar 5 menit (bila ada ADB: `adb shell dumpsys deviceidle force-idle`), nyalakan | Sisa waktu akurat (deviasi < 2 dtk), transisi fase tepat |
| D-12 | TM-12 | Sesi aktif, kill proses dari Pengaturan > Aplikasi (bukan Force Stop bila bisa dibedakan), buka lagi | Fase & sisa waktu pulih dari DataStore, tidak reset |
| D-13 | PM-01 | Install bersih, lewati semua izin onboarding, jalankan Anti-Mager penuh | Siklus selesai in-app tanpa crash/paksaan ke Settings |
| D-14 | PM-02 | Di Aturan, ketuk Aktifkan untuk tiap izin | Dialog disclosure lokal muncul dulu sebelum layar Settings sistem |
| D-15 | PM-03/04 | Saat OFFLINE_REST, telepon masuk dari nomor lain; angkat, lalu akhiri saat sisa ±2 menit | UI panggilan tampil penuh; setelah selesai overlay kembali sendiri |
| D-16 | PM-05 | Alarm sistem 2 menit ke depan, masuk OFFLINE_REST | Alarm berbunyi penuh, dismiss/snooze tampil di atas overlay |
| D-17 | PM-06 | Saat kunci aktif, buka dialer darurat dari lock screen (**jangan** menekan panggil) | Dialer darurat tidak terintersep |
| D-18 | PM-07 | Aktifkan Focus Mode OS (Digital Wellbeing) menangguhkan ≥1 aplikasi, nyalakan Gate, mulai FOCUS | FOCUS mulai; pengingat jangan matikan mode muncul di OFFLINE_REST |
| D-19 | PM-08 | Perangkat/emulator API 26–27 atau tanpa Focus Mode: mulai FOCUS dengan Gate menyala | Tombol "Jalankan dengan mode pengunci Shuuchuu" tersedia & berfungsi |
| D-20 | PM-09/10 | Flip Phone aktif di OFFLINE_REST: angkat 6 dtk lalu telungkupkan; ulangi angkat 12 dtk | 6 dtk: getar peringatan, bonus +50 tetap. 12 dtk: bonus gugur, timer lanjut |
| D-21 | EE-01/02 | Tahan sudut kanan bawah 4,5 dtk lalu lepas; ulangi tahan ≥5 dtk | 4,5 dtk: progress reset, dialog tidak muncul. ≥5 dtk: dialog kode 36 karakter baru |
| D-22 | EE-03 | Di kolom kode darurat, tekan lama & coba paste dari clipboard/toolbar | Teks tempelan tidak tertulis; ketik manual 1 per 1 berfungsi |
| D-23 | DT-04 | Beri usage access, pakai HP sehari, buka Statistik/Aturan keesokan harinya | Screen time kemarin terisi; saran blokir top 7 hari muncul |
| D-24 | PV-01 | Kirim notifikasi berisi teks unik saat FOCUS (aplikasi di-mute); periksa ringkasan REWARD | Hanya counter bertambah; teks tidak tampil di mana pun di aplikasi |
| D-25 | PV-02 | FOCUS berjalan di latar, cabut Usage Access + Overlay di Settings | Tidak crash, timer akurat, banner degradasi di Beranda |
| D-26 | PV-04 | Jadwal tidur 22:00, ubah zona waktu perangkat (WIB→JST) | Alarm mengikuti 22:00 waktu lokal baru; riwayat lama utuh |
| D-27 | §6.8 | `adb shell am start -W -n com.shuuchuu.app/.MainActivity` build release, 3× (cold) | TotalTime < 1,5 dtk |
| D-28 | §6.8 | Buka tab Statistik > Tahunan dengan data setahun (atau data uji) | Heatmap tampil tanpa jank terasa |
| D-29 | §6.8 | Selesaikan blok sampai STANDBY, `adb shell dumpsys activity services com.shuuchuu.app` | Tidak ada ShuuchuuMonitorService berjalan |
| D-30 | §6.8 | Catat % baterai Shuuchuu di Pengaturan setelah 24 jam standby & setelah FOCUS 60 menit layar mati | Standby ~0%; sesi < 3% di atas baseline |
| D-31 | §6.8 | Di ruang gelap, OFFLINE_REST di layar OLED | Latar hitam pekat menyatu bezel; layar mati sendiri sesuai timeout sistem |
| D-32 | §6.8 | TalkBack menyala: jelajahi 4 tab, mulai sesi, Emergency Exit. Lalu font sistem 1,5× dan 2,0× di lebar 360dp | Semua kontrol berlabel Indonesia jelas; tidak ada teks terpotong/tumpang tindih |
| D-33 | Alarm transisi | Install bersih: onboarding slide tema | Chip Sistem terpilih, tampilan mengikuti perangkat; ketuk Sumi/Washi berubah saat itu juga |
| D-34 | Alarm transisi | FOCUS selesai layar menyala di aplikasi lain, lalu ulangi dari lockscreen | Heads-up muncul; tap Oke, Istirahat/Overtime di notifikasi benar-benar menjalankan pilihan dan ringtone berhenti |
| D-35 | Confirm transisi | FOCUS/REWARD selesai, jangan respons beberapa menit | Ringtone tetap berulang, tidak pindah sesi otomatis; lama menunggu tampil; confirm baru timer berikutnya jalan |
| D-36 | Alarm transisi | Selesaikan REST, REWARD, COOLDOWN, Prepare Sleep (overlay & DND Shuuchuu aktif) | Tiap fase menunggu confirm di layar/notifikasi; ringtone berhenti hanya setelah confirm; telepon aktif tidak ditimpa bunyi |
| D-37 | Gerbang Reward | Gerbang Focus aktif, Focus Mode OS ON, selesaikan FOCUS+REST | Alarm + layar "Matikan Focus Mode OS", REWARD belum jalan; tombol membuka Wellbeing tanpa tertutup overlay; matikan Focus lalu tekan Oke, Mulai Reward; DND pulih |
| D-38 | Alarm Reward | Selama REWARD buka aplikasi lain / matikan layar sampai timer habis | Ringtone langsung bunyi + heads-up "Reward selesai"; COOLDOWN belum jalan sampai Oke, Masuk Transisi ditekan |
| D-39 | Confirm recovery | Saat menunggu confirm Reward/Transisi, kill proses lalu buka lagi (dan reboot bila bisa) | Keadaan menunggu + lama menunggu pulih, ringtone/notifikasi muncul lagi, confirm menjalankan fase berikutnya |
| D-40 | Dynamic Island | Selama FOCUS/REWARD buka aplikasi lain, layar menyala | Pill kecil di atas tengah: titik warna fase + nama fase + sisa waktu; tap pill membuka Shuuchuu; di aplikasi Shuuchuu sendiri pill hilang |
| D-41 | Dynamic Island | Biarkan FOCUS lalu REWARD selesai sambil di aplikasi lain | Pill membesar (spring) jadi kartu confirm; tombol Oke/Overtime bekerja; ringtone berhenti setelah confirm; island menyusut ke pill fase berikutnya |
| D-42 | Dynamic Island | Matikan toggle Dynamic Island di Aturan > Penguncian & Sensor, ulangi sesi | Pill selama sesi hilang, tetapi island tetap membesar meminta confirm saat pindah sesi |
| D-43 | Floating OEM | Aturan > Status Izin: baca importance kanal alarm, buka Pengaturan Notifikasi | Kanal alarm Tinggi; di HyperOS/MIUI aktifkan "Floating notifications"/"Notifikasi melayang" Shuuchuu bila menu ada, lalu ulangi D-34 |
| D-44 | Auto-launch + flip wajib | Confirm "Oke, Istirahat" dari island/notifikasi saat di aplikasi lain | Shuuchuu langsung terbuka ke layar kunci istirahat; instruksi "Balik HP-nya" tampil |
| D-45 | Flip wajib | Masuk Istirahat/Transisi, jangan balik HP >10 detik; lalu telungkupkan; angkat lagi >5 detik | Getar berdenyut tiap ±2 detik sampai telungkup, berhenti seketika saat telungkup, mulai lagi setelah diangkat; telepon masuk tidak digetarkan |
| D-46 | Flip-to-Tick | Masuk Istirahat, jangan flip 30 detik; flip; angkat lagi | Timer PAUSE selama belum telungkup (sisa tidak berkurang), jalan setelah flip + getar konfirmasi 60ms, pause+getar waveform lagi setelah grace 5 detik diangkat |
| D-47 | Alarm Reward latar | Confirm Reward, lalu buka aplikasi lain sampai timer Reward habis; ulangi layar mati; ulangi swipe Shuuchuu dari recents selama Reward | Ringtone + notifikasi "Reward selesai" + island expanded muncul tanpa membuka Shuuchuu; COOLDOWN belum jalan sampai confirm |
| D-48 | Alarm semua fase latar | Biarkan FOCUS, REST, REWARD, COOLDOWN, Prepare Sleep selesai di aplikasi lain/layar mati | Tiap akhir fase berbunyi + notifikasi/island confirm; tidak ada fase yang baru berbunyi setelah aplikasi dibuka |
| D-49 | Timer notifikasi | Mulai sesi, tarik shade notifikasi; pause flip di istirahat; tunggu confirm | Notifikasi persisten memuat fase + sisa mm:ss yang bergerak (chronometer); pause flip menampilkan "Timer pause"; menunggu confirm menampilkan keadaan confirm, bukan angka basi; tap membuka Shuuchuu |
| D-50 | Live Updates | Android 16/API 36: mulai sesi, tekan Home; cek Aturan > Status Izin. Ulangi Android <16 bila ada | API 36 + toggle aktif: chip timer di status bar dekat jam; Status Izin menyatakan aktif dan tombol Pengaturan Live Updates membuka layar sistem. <API 36: Status Izin jujur tidak didukung, pill overlay tetap jalan |
| D-51 | Pill status bar/kamera | Selama FOCUS/REWARD buka aplikasi lain, layar menyala, portrait + landscape | Pill ringkas sejajar status bar/cutout kamera tengah, tidak menutupi jam permanen secara mengganggu; tap pill membuka Shuuchuu; sentuhan di samping pill diteruskan ke aplikasi lain |
| D-52 | Island expanded | Biarkan REWARD selesai di aplikasi lain | Kartu confirm turun di bawah status bar, tombol Oke, Masuk Transisi bisa diketuk penuh, ringtone berhenti setelah confirm |
| D-53 | Island + notif minimize | Mulai belajar (FOCUS), tekan Home/minimize, tunggu 5 detik, screenshot status bar + shade | Pill "Fokus mm:ss" tampil tepat di bawah status bar; notifikasi persisten timer ada di shade walau DND Shuuchuu aktif; chip Live Update tampil bila Android 16 |
| D-54 | Diagnostik sesi | Bila D-53 gagal: buka Shuuchuu > Aturan > Status Izin, screenshot baris "Diagnostik sesi terakhir" | Baris memuat service hidup, startForeground, notifikasi terposting, island terpasang/gagal+alasan, keputusan overlay, aplikasi depan terdeteksi |
| D-55 | Kanal bersih | Pengaturan > Aplikasi > Shuuchuu > Notifikasi | Hanya satu "Alarm transisi fase" dan satu "Sesi fokus berjalan" |
| D-56 | Anti-flicker pill+notif | Mulai belajar, minimize/Home, amati pill + ikon/chip notifikasi status bar selama 1 menit penuh tanpa menyentuh HP | Pill dan notifikasi diam stabil (tidak muncul-hilang berkala); angka pill berkurang tiap detik, chronometer notifikasi bergerak |
| D-57 | Diagnostik stabilitas | Setelah D-56: Aturan > Status Izin, baca baris diagnostik | Island dipasang 1x, dilepas 0x selama minimize; notifikasi diposting hanya beberapa kali (bukan tiap detik) |
| D-58 | Crash latar 1.0.6 | Install 1.0.7, mulai belajar, minimize ke launcher 2 menit, buka aplikasi lain | Tidak ada dialog "keeps stopping"; pill + notifikasi stabil; UI normal |
| D-59 | Crash terakhir | Bila dialog crash muncul lagi: buka Shuuchuu > Aturan > Status Izin > "Crash terakhir" > Salin/Bagikan Crash, kirim teksnya | Stack trace lokal terbaca (waktu, versi, thread, exception); tidak perlu View summary sistem |
| D-60 | Getar escape mati | Istirahat No HP belum flip sampai getar; tahan sudut Emergency Exit, ketik kode sebagian, lalu batalkan | Getar mati total selama tahan/dialog/mengetik; timer tetap pause; setelah batal getar flip normal lagi |
| D-61 | Island tidak dobel | Android 16 Live Updates aktif: mulai FOCUS, minimize; biarkan fase selesai di aplikasi lain | Hanya capsule OS yang tampil (pill overlay sembunyi); kartu expanded confirm tetap muncul saat transisi. Diagnostik: indikator timer=Live Updates OS |
| D-62 | Teks notifikasi menit | Mulai Anti-Mager, minimize, cek notifikasi pada sisa sekitar 09:22 dan 08:59 | Teks "Sisa 10 mnt" lalu "Sisa 9 mnt", capsule 10m lalu 9m; tidak ada "Sisa 10:00" basi, tidak berkedip tiap detik |
| D-63 | Capsule mm:ss realtime | Mulai Anti-Mager, minimize ke launcher, amati capsule HyperIsland/Live Updates 1 menit penuh; lalu pause flip dan tunggu confirm | Capsule berdetik mm:ss (09:59 → 09:58 → …) stabil tanpa kedip/muncul-hilang; shade chronometer sinkron; pause flip capsule "Flip", menunggu confirm "Oke", bukan hitung mundur jalan |
| D-64 | Capsule mm:ss short text | Install 1.0.10, mulai Anti-Mager, minimize ke launcher, amati capsule 1 menit penuh; matikan layar 30 detik lalu nyalakan | Capsule berdetik mm:ss (08:49 \u2192 08:48 \u2192 \u2026) stabil tanpa kedip/muncul-hilang/heads-up; bangun layar capsule langsung sinkron; pause flip "Flip", confirm "Oke" |
