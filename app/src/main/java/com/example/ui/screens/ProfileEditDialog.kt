package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

object ProfileAvatarHelper {
    private const val AVATAR_FILE_NAME = "netnot_profile_avatar.jpg"

    fun saveAvatarFromUri(context: Context, uri: Uri): String? {
        return runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            } ?: return null

            val side = min(raw.width, raw.height)
            val startX = (raw.width - side) / 2
            val startY = (raw.height - side) / 2
            val square = Bitmap.createBitmap(raw, startX, startY, side, side)
            val scaled = Bitmap.createScaledBitmap(square, 320, 320, true)
            if (square !== raw) square.recycle()
            if (scaled !== square) raw.recycle()

            val file = File(context.filesDir, AVATAR_FILE_NAME)
            FileOutputStream(file).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
            scaled.recycle()
            AVATAR_FILE_NAME
        }.getOrNull()
    }

    fun loadAvatarBitmap(context: Context, fileName: String?): Bitmap? {
        if (fileName.isNullOrBlank()) return null
        val file = File(context.filesDir, fileName)
        if (!file.exists()) return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    fun deleteAvatar(context: Context, fileName: String?) {
        if (fileName.isNullOrBlank()) return
        runCatching { File(context.filesDir, fileName).delete() }
    }
}

@Composable
fun ProfileEditDialog(
    initialDisplayName: String,
    initialEmail: String,
    initialBio: String,
    initialAvatarFileName: String?,
    rootPublicKeyFingerprint: String,
    onSaveProfile: (displayName: String, email: String, bio: String, avatarFileName: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var displayName by remember { mutableStateOf(initialDisplayName) }
    var email by remember { mutableStateOf(initialEmail) }
    var bio by remember { mutableStateOf(initialBio) }
    var avatarFile by remember { mutableStateOf(initialAvatarFileName) }
    var avatarRefreshTick by remember { mutableStateOf(0) }

    val avatarBitmap = remember(avatarFile, avatarRefreshTick) {
        ProfileAvatarHelper.loadAvatarBitmap(context, avatarFile)
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val saved = ProfileAvatarHelper.saveAvatarFromUri(context, uri)
            if (saved != null) {
                avatarFile = saved
                avatarRefreshTick++
            }
        }
    }

    val monogram = displayName.trim().firstOrNull()?.uppercaseChar()?.toString()
        ?: email.trim().firstOrNull()?.uppercaseChar()?.toString()
        ?: "N"

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("PROFİL & KİMLİK", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Kapat", modifier = Modifier.size(18.dp))
                    }
                }

                // Avatar Picker Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                            .testTag("profile_avatar_pick_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (avatarBitmap != null) {
                            Image(
                                bitmap = avatarBitmap.asImageBitmap(),
                                contentDescription = "Profil Fotoğrafı",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(60.dp)
                            )
                        } else {
                            Text(
                                text = monogram,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                onClick = {
                                    photoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(Icons.Filled.CameraAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                    Text("Fotoğraf Seç", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            if (avatarBitmap != null) {
                                Surface(
                                    onClick = {
                                        ProfileAvatarHelper.deleteAvatar(context, avatarFile)
                                        avatarFile = null
                                        avatarRefreshTick++
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Fotoğrafı Kaldır", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                        Text(
                            text = "Root PK: ${rootPublicKeyFingerprint.take(10)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Ad Soyad / Takma Ad") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("profile_name_input")
                )

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("E-posta veya Kimlik Adresi") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("profile_email_input")
                )

                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it },
                    label = { Text("Unvan / Durum Notu") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("profile_bio_input")
                )

                Spacer(modifier = Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("İPTAL")
                    }
                    Button(
                        onClick = {
                            onSaveProfile(displayName, email, bio, avatarFile)
                            onDismiss()
                        },
                        modifier = Modifier.testTag("profile_save_button")
                    ) {
                        Text("GÜNCELLE")
                    }
                }
            }
        }
    }
}
