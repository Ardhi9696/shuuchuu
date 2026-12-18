# R8 rules Shuuchuu (M5). Sebagian besar stack (Compose, Hilt,
# SQLDelight, WorkManager, DataStore) membawa consumer rules sendiri;
# file ini hanya menjaga titik refleksi milik aplikasi.

# Nama kelas worker disimpan WorkManager di database-nya dan
# diinstansiasi lewat refleksi saat proses berikutnya hidup.
-keep class com.shuuchuu.app.platform.worker.** { *; }

# Skema & query SQLDelight diakses lewat kode hasil generate yang
# direferensikan langsung; jaga nama paket data agar mapping file
# tetap mudah dibaca saat menelusuri crash.
-keep class com.shuuchuu.app.data.db.** { *; }

# Atribut untuk stack trace yang berguna.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
