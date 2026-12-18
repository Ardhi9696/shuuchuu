package com.shuuchuu.app.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import com.shuuchuu.app.data.db.ShuuchuuDatabase
import com.shuuchuu.app.domain.profile.SyncStatus
import com.shuuchuu.app.domain.profile.UserProfile
import com.shuuchuu.app.domain.profile.normalizeDisplayName
import com.shuuchuu.app.domain.profile.normalizeEmail
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max

/**
 * Profil akun lokal: satu baris [user_profile] + foto di penyimpanan
 * internal aplikasi (filesDir/profile/). Persiapan sinkronisasi cloud
 * nanti — versi ini tidak mengirim apa pun keluar perangkat dan tidak
 * mendeklarasikan izin INTERNET/storage.
 */
@Singleton
class ProfileRepository @Inject constructor(
    private val database: ShuuchuuDatabase,
    @ApplicationContext private val context: Context,
) {
    private val queries get() = database.shuuchuuDatabaseQueries

    fun loadProfile(): UserProfile? =
        queries.getUserProfile().executeAsOneOrNull()?.let { row ->
            UserProfile(
                accountId = row.account_id,
                displayName = row.display_name,
                email = row.email,
                photoFileName = row.photo_file_name,
                createdAtMs = row.created_at_ms,
                updatedAtMs = row.updated_at_ms,
                syncStatus = SyncStatus.fromStoredName(row.sync_status),
            )
        }

    /**
     * Simpan nama/email. account_id UUID dibuat sekali saat profil
     * pertama disimpan dan dipertahankan pada perubahan berikutnya;
     * created_at tidak berubah, updated_at selalu segar.
     */
    fun saveProfile(displayName: String, email: String): UserProfile {
        val existing = loadProfile()
        val now = System.currentTimeMillis()
        val profile = UserProfile(
            accountId = existing?.accountId ?: UUID.randomUUID().toString(),
            displayName = normalizeDisplayName(displayName),
            email = normalizeEmail(email),
            photoFileName = existing?.photoFileName,
            createdAtMs = existing?.createdAtMs ?: now,
            updatedAtMs = now,
            syncStatus = SyncStatus.LOCAL_ONLY,
        )
        persist(profile)
        return profile
    }

    /**
     * Salin foto pilihan Photo Picker ke internal storage: decode
     * dengan sampling, terapkan orientasi EXIF, downscale maks
     * [MAX_PHOTO_PX]px, simpan JPEG. Profil harus sudah ada (nama/email
     * tersimpan) agar account_id tidak dibuat tanpa identitas.
     */
    fun setProfilePhoto(source: Uri): UserProfile {
        val existing = loadProfile()
            ?: throw IllegalStateException(
                "Simpan nama dan email dulu sebelum memilih foto.",
            )
        val bitmap = decodeDownscaled(source)
            ?: throw IllegalArgumentException(
                "Foto tidak bisa dibaca. Coba pilih gambar lain.",
            )
        val dir = profileDir().apply { mkdirs() }
        val file = File(dir, PHOTO_FILE_NAME)
        FileOutputStream(file).use { out ->
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)) {
                throw IllegalStateException("Foto gagal disimpan.")
            }
        }
        if (!bitmap.isRecycled) bitmap.recycle()
        val updated = existing.copy(
            photoFileName = PHOTO_FILE_NAME,
            updatedAtMs = System.currentTimeMillis(),
        )
        persist(updated)
        return updated
    }

    /** Hapus foto profil (file + kolom), profil nama/email tetap ada. */
    fun removeProfilePhoto(): UserProfile? {
        val existing = loadProfile() ?: return null
        deletePhotoFile()
        val updated = existing.copy(
            photoFileName = null,
            updatedAtMs = System.currentTimeMillis(),
        )
        persist(updated)
        return updated
    }

    /** File foto profil saat ini, atau null bila belum ada/hilang. */
    fun profilePhotoFile(profile: UserProfile?): File? {
        val name = profile?.photoFileName ?: return null
        val file = File(profileDir(), name)
        return file.takeIf { it.exists() && it.length() > 0 }
    }

    /** Hapus profil + file foto (bagian Hapus Semua Data). */
    fun deleteProfileAndPhoto() {
        queries.deleteUserProfile()
        deletePhotoFile()
        profileDir().delete()
    }

    private fun persist(profile: UserProfile) {
        queries.upsertUserProfile(
            accountId = profile.accountId,
            displayName = profile.displayName,
            email = profile.email,
            photoFileName = profile.photoFileName,
            createdAtMs = profile.createdAtMs,
            updatedAtMs = profile.updatedAtMs,
            syncStatus = profile.syncStatus.name,
        )
    }

    private fun profileDir(): File = File(context.filesDir, "profile")

    private fun deletePhotoFile() {
        val file = File(profileDir(), PHOTO_FILE_NAME)
        if (file.exists() && !file.delete()) {
            Log.w(TAG, "File foto profil gagal dihapus: ${file.name}")
        }
    }

    /**
     * Decode gambar dari [source] dengan batas ukuran dan orientasi
     * EXIF. Mengembalikan null (dengan log) bila stream tidak terbaca
     * atau bukan gambar; pemanggil mengubahnya jadi pesan error user.
     */
    private fun decodeDownscaled(source: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            resolver.openInputStream(source)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }
        }.onFailure { Log.e(TAG, "Membaca batas foto profil gagal", it) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            Log.w(TAG, "Foto profil bukan gambar yang terbaca")
            return null
        }

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_PHOTO_PX) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = runCatching {
            resolver.openInputStream(source)?.use { input ->
                BitmapFactory.decodeStream(input, null, options)
            }
        }.onFailure { Log.e(TAG, "Decode foto profil gagal", it) }
            .getOrNull() ?: return null

        val rotated = applyExifOrientation(source, decoded)
        val longest = max(rotated.width, rotated.height)
        if (longest <= MAX_PHOTO_PX) return rotated
        val scale = MAX_PHOTO_PX.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            rotated,
            (rotated.width * scale).toInt().coerceAtLeast(1),
            (rotated.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== rotated && !rotated.isRecycled) rotated.recycle()
        return scaled
    }

    private fun applyExifOrientation(source: Uri, bitmap: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(source)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.onFailure { Log.w(TAG, "Membaca EXIF foto profil gagal", it) }
            .getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val transformed = runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.onFailure { Log.w(TAG, "Transformasi orientasi foto gagal", it) }
            .getOrNull() ?: return bitmap
        if (transformed !== bitmap && !bitmap.isRecycled) bitmap.recycle()
        return transformed
    }

    private companion object {
        const val TAG = "ProfileRepository"
        const val PHOTO_FILE_NAME = "avatar.jpg"
        const val MAX_PHOTO_PX = 512
    }
}
