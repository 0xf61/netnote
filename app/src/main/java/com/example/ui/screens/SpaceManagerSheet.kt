package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DeviceInfo
import com.example.model.PERSONAL_SPACE_ID
import com.example.model.SpaceMemberInfo
import com.example.model.SpaceRole
import com.example.model.SpaceSummary
import com.example.ui.components.NothingCard
import com.example.ui.components.StatusLedPill
import com.example.ui.theme.NothingRed
import com.example.ui.theme.PhosphorGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpaceManagerSheet(
    spaces: List<SpaceSummary>,
    activeSpaceId: String,
    members: List<SpaceMemberInfo>,
    devices: List<DeviceInfo>,
    activeUserId: String,
    rootPublicKeyB64: String,
    rootPublicKeyFingerprint: String,
    lastPairingPin: String?,
    lastPairingToken: String?,
    onSelectSpace: (String) -> Unit,
    onCreateSpace: (String) -> Unit,
    onInviteMember: (email: String, pubKeyB64: String, role: SpaceRole) -> Unit,
    onRevokeAndRotate: (spaceId: String, userId: String, email: String) -> Unit,
    onGeneratePairingToken: () -> Unit,
    onImportPairingToken: (token: String, pin: String) -> Unit,
    onRevokeDevice: (String) -> Unit,
    onCopyFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var newSpaceName by remember { mutableStateOf("") }
    var inviteEmail by remember { mutableStateOf("") }
    var invitePubKey by remember { mutableStateOf("") }
    var inviteRole by remember { mutableStateOf(SpaceRole.EDITOR) }
    var importToken by remember { mutableStateOf("") }
    var importPin by remember { mutableStateOf("") }

    val activeSpace = spaces.firstOrNull { it.spaceId == activeSpaceId }
    val activeSpaceMembers = members.filter { it.spaceId == activeSpaceId && !it.isRevoked }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("SPACES & ANAHTAR ZİNCİRİ", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    Text("Zero-Knowledge Ekip Alanları & ACL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Kapat")
                }
            }

            // 1. Root Identity Public Key Card
            NothingCard(accentBorder = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        Text("ROOT IDENTITY (RSA-2048)", style = MaterialTheme.typography.titleSmall)
                    }
                    StatusLedPill(label = "PK:$rootPublicKeyFingerprint", dotColor = PhosphorGreen)
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Açık anahtarınızı ekip arkadaşlarınızla paylaşın; Space_Key bu anahtarla asimetrik (RSA-OAEP-SHA256) olarak sarılarak yalnızca sizin cihazınızda çözülür.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(rootPublicKeyB64))
                        onCopyFeedback("Root Public Key kopyalandı")
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("copy_root_public_key"),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("AÇIK ANAHTARI KOPYALA", style = MaterialTheme.typography.labelLarge)
                }
            }

            // 2. Create New Encrypted Space
            NothingCard {
                Text("YENİ ŞİFRELİ SPACE OLUŞTUR", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = newSpaceName,
                        onValueChange = { newSpaceName = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("new_space_name_input"),
                        singleLine = true,
                        placeholder = { Text("Örn: Yazılım Ekibi", style = MaterialTheme.typography.bodySmall) }
                    )
                    Button(
                        onClick = {
                            if (newSpaceName.isNotBlank()) {
                                onCreateSpace(newSpaceName)
                                newSpaceName = ""
                            }
                        },
                        enabled = newSpaceName.isNotBlank(),
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("create_space_button"),
                        shape = CircleShape
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("EKLE", style = MaterialTheme.typography.labelMedium)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    spaces.forEach { sp ->
                        val selected = sp.spaceId == activeSpaceId
                        Surface(
                            onClick = { onSelectSpace(sp.spaceId) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.background,
                            border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = sp.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "v${sp.keyVersion} · ${sp.memberCount} üye · KF:${sp.keyFingerprint}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MaterialTheme.colorScheme.background.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = if (selected) "AKTİF" else "SEÇ",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 3. Space Members ACL, Asymmetric Invitation & Key Rotation
            if (activeSpace != null && activeSpace.spaceId != PERSONAL_SPACE_ID) {
                NothingCard(accentBorder = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${activeSpace.name.uppercase()} · ÜYE & ACL", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Text("KEY v${activeSpace.keyVersion}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    activeSpaceMembers.forEach { member ->
                        val isMe = member.userId == activeUserId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isMe) "${member.email} (Siz)" else member.email,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${member.role.labelTr} · PK:${member.publicKeyFingerprint} · Sarılı:${member.encryptedKeyPreview}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!isMe) {
                                IconButton(
                                    onClick = { onRevokeAndRotate(activeSpace.spaceId, member.userId, member.email) },
                                    modifier = Modifier.testTag("revoke_member_${member.userId}")
                                ) {
                                    Icon(
                                        Icons.Filled.PersonRemove,
                                        contentDescription = "Üyeyi çıkar ve Space anahtarını döndür",
                                        tint = NothingRed
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text("ÜYE DAVET ET (RSA-OAEP ANAHTAR SARMA)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = inviteEmail,
                        onValueChange = { inviteEmail = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("invite_member_email"),
                        singleLine = true,
                        placeholder = { Text("mehmet@sirket.com", style = MaterialTheme.typography.bodySmall) }
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = invitePubKey,
                        onValueChange = { invitePubKey = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = { Text("Açık anahtar (boş bırakılırsa yerel test anahtarı üretilir)", style = MaterialTheme.typography.bodySmall) }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SpaceRole.entries.forEach { r ->
                            val selected = inviteRole == r
                            Surface(
                                onClick = { inviteRole = r },
                                modifier = Modifier.weight(1f),
                                shape = CircleShape,
                                color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.background,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Text(
                                    text = r.labelTr,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = {
                            onInviteMember(inviteEmail, invitePubKey, inviteRole)
                            inviteEmail = ""
                            invitePubKey = ""
                        },
                        enabled = inviteEmail.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("invite_member_button"),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Filled.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("DAVET ET & ANAHTARI PAYLAŞ", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // 4. Multi-Device Linking (PIN-Sealed Root Identity Bundle)
            NothingCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Smartphone, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("BAĞLI CİHAZLAR & EŞLEŞTİRME", style = MaterialTheme.typography.titleSmall)
                }
                Spacer(modifier = Modifier.height(8.dp))
                devices.forEach { dev ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (dev.isCurrentDevice) "${dev.deviceName} (Bu cihaz)" else dev.deviceName,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "ID: ${dev.deviceId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!dev.isCurrentDevice) {
                            IconButton(onClick = { onRevokeDevice(dev.deviceId) }) {
                                Icon(Icons.Filled.Close, contentDescription = "Cihazı çıkar", tint = NothingRed)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onGeneratePairingToken,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("generate_device_link_button"),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("PIN KORUMALI EŞLEŞTİRME KODU ÜRET", style = MaterialTheme.typography.labelLarge)
                }

                if (lastPairingPin != null && lastPairingToken != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("PIN: $lastPairingPin", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.secondary)
                            Text(
                                text = lastPairingToken.take(42) + "…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(lastPairingToken))
                                    onCopyFeedback("Şifreli eşleştirme paketi kopyalandı (PIN: $lastPairingPin)")
                                },
                                modifier = Modifier.height(48.dp),
                                shape = CircleShape
                            ) {
                                Text("PAKETİ KOPYALA", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text("BAŞKA CİHAZDAN EŞLEŞTİRME AL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = importToken,
                        onValueChange = { importToken = it },
                        modifier = Modifier.weight(2f),
                        singleLine = true,
                        placeholder = { Text("NNLINK1:...", style = MaterialTheme.typography.bodySmall) }
                    )
                    OutlinedTextField(
                        value = importPin,
                        onValueChange = { importPin = it.filter(Char::isDigit).take(6) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("PIN", style = MaterialTheme.typography.bodySmall) }
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Button(
                    onClick = {
                        onImportPairingToken(importToken, importPin)
                        importToken = ""
                        importPin = ""
                    },
                    enabled = importToken.isNotBlank() && importPin.length == 6,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = CircleShape
                ) {
                    Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("CİHAZI BAĞLA", style = MaterialTheme.typography.labelLarge)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}
