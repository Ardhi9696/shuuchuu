package com.shuuchuu.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shuuchuu.app.domain.profile.UserProfile
import java.io.File

/**
 * Avatar profil lingkaran: foto internal bila ada, fallback inisial
 * nama di lingkaran vermilion (atau kanji 集中 bila profil belum ada).
 * Bitmap di-decode sekali per perubahan file (kunci path+updatedAt).
 */
@Composable
fun ProfileAvatar(
    profile: UserProfile?,
    photoFile: File?,
    size: Dp = 56.dp,
    modifier: Modifier = Modifier,
) {
    val bitmap = remember(photoFile?.absolutePath, profile?.updatedAtMs) {
        photoFile?.let { file ->
            runCatching { BitmapFactory.decodeFile(file.absolutePath) }
                .getOrNull()
        }
    }
    val label = profile?.displayName?.let { "Foto profil $it" }
        ?: "Profil belum dibuat"
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        } else {
            Text(
                text = profile?.initials ?: "集中",
                color = MaterialTheme.colorScheme.onPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * 0.36f).sp,
            )
        }
    }
}
