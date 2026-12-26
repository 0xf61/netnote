package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.NetNotSettings
import com.example.sync.P2pSyncState
import com.example.sync.QrCodeGenerator
import com.example.ui.theme.FiraCodeFontFamily
import com.example.ui.theme.NetNotOrange
import com.example.ui.theme.PhosphorGreen
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SyncNetworkScreen(
    syncState: P2pSyncState,
    settings: NetNotSettings,
    vaultFingerprint: String,
    webSessionKeyHashParam: String?,
    lanAuthToken: String? = null,
    onEnsureServerActive: () -> Unit,
    onToggleP2p: (Boolean) -> Unit,
    onToggleWebUi: (Boolean) -> Unit,
    onSyncAllNow: () -> Unit,
    onToggleManualDiscovery: () -> Unit,
    onManualPeerSync: (host: String, port: Int) -> Unit,
    onRemovePeer: (host: String, port: Int) -> Unit,
    onScanWebPairQr: (String) -> Unit = {},
    onCopyMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var manualHost by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf(settings.syncPort.toString()) }
    var showLegacyQrAndLink by remember { mutableStateOf(false) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.forLanguageTag("tr")) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    LaunchedEffect(Unit) {
        onEnsureServerActive()
    }

    val scheme = if (syncState.isTlsEnabled) "https" else "http"
    val webUiBaseUrl = "$scheme://${syncState.localIpAddress}:${syncState.port}"
    val webUiQrLoginUrl = remember(webUiBaseUrl, webSessionKeyHashParam, lanAuthToken) {
        val hashParts = buildList {
            if (!webSessionKeyHashParam.isNullOrBlank()) add("key=$webSessionKeyHashParam")
            if (!lanAuthToken.isNullOrBlank()) add("token=$lanAuthToken")
        }
        if (hashParts.isNotEmpty()) {
            "$webUiBaseUrl/#${hashParts.joinToString("&")}"
        } else {
            webUiBaseUrl
        }
    }
    val qrBitmap = remember(webUiQrLoginUrl, settings.lanWebUiEnabled, syncState.serverRunning, showLegacyQrAndLink) {
        if (showLegacyQrAndLink && settings.lanWebUiEnabled && syncState.serverRunning) {
            QrCodeGenerator.generateBitmap(webUiQrLoginUrl, 480)
        } else null
    }
    val launchWebQrScanner: () -> Unit = {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        runCatching {
            GmsBarcodeScanning.getClient(context, options)
                .startScan()
                .addOnSuccessListener { barcode ->
                    val raw = barcode.rawValue
                    if (!raw.isNullOrBlank()) {
                        onScanWebPairQr(raw)
                    } else {
                        onCopyMessage("QR içerik okunamadı")
                    }
                }
                .addOnFailureListener { err ->
                    onCopyMessage("QR tarayıcı başlatılamadı: ${err.localizedMessage ?: "Play Hizmetleri gerekli"}")
                }
        }.onFailure { err ->
            onCopyMessage("QR tarayıcı açılamadı: ${err.localizedMessage ?: "Desteklenmiyor"}")
        }
    }

    // Calm traffic-light dot: green when reachable/ready, orange when a paired peer is unreachable, muted when offline
    val syncDotColor = when {
        !syncState.serverRunning -> MaterialTheme.colorScheme.onSurfaceVariant
        syncState.hasUnreachablePeer -> NetNotOrange
        else -> PhosphorGreen
    }
    val syncStatusLabel = when {
        !syncState.serverRunning -> "Kapalı"
        syncState.isDiscovering -> "Cihaz aranıyor..."
        syncState.hasUnreachablePeer -> "Eşe ulaşılamıyor"
        else -> "Açık · Port ${syncState.port} dinliyor (HTTPS)"
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Minimal Status & Sync Card (zero harsh border, zero FP/technical spam)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(syncDotColor)
                            )
                            Text(
                                text = syncStatusLabel,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = buildString {
                                append("${syncState.localIpAddress}:${syncState.port}")
                                if (syncState.lastSyncMillis > 0L) {
                                    append(" · ")
                                    append(timeFmt.format(Date(syncState.lastSyncMillis)))
                                }
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FiraCodeFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Surface(
                        onClick = onSyncAllNow,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("button_sync_all_peers"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Sync,
                                contentDescription = "Eşitle",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Eşitle",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        }

        // 2. Clean Switches Card (Auto Discovery + Web UI)
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lan,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Arka plan LAN eşitleme",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Switch(
                            checked = settings.p2pSyncEnabled,
                            onCheckedChange = onToggleP2p,
                            modifier = Modifier.testTag("switch_p2p_sync")
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Web arayüzü",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Switch(
                            checked = settings.lanWebUiEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val hasNotif = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!hasNotif) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                }
                                onToggleWebUi(enabled)
                            },
                            modifier = Modifier.testTag("switch_lan_webui")
                        )
                    }

                    if (settings.lanWebUiEnabled) {
                        // Server Status Pill + HTTPS URL
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.background
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = null,
                                            tint = if (syncState.serverRunning) PhosphorGreen else NetNotOrange,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = if (syncState.serverRunning) {
                                                "Açık · Port ${syncState.port} dinliyor (HTTPS)"
                                            } else {
                                                syncState.statusLine
                                            },
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (syncState.serverRunning) PhosphorGreen else NetNotOrange
                                        )
                                    }
                                    Text(
                                        text = "TLS + E2E",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FiraCodeFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                // Base HTTPS Address row (open once on PC browser)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = webUiBaseUrl,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FiraCodeFontFamily),
                                        color = PhosphorGreen,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(webUiBaseUrl))
                                            onCopyMessage("HTTPS adresi kopyalandı")
                                        }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ContentCopy,
                                            contentDescription = "Adresi Kopyala",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }

                                // Primary action: WhatsApp Web-style reverse QR scan
                                Surface(
                                    onClick = launchWebQrScanner,
                                    enabled = syncState.serverRunning,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("btn_scan_web_pair_qr"),
                                    shape = CircleShape,
                                    color = if (syncState.serverRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .padding(horizontal = 14.dp, vertical = 11.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.QrCodeScanner,
                                            contentDescription = "Web QR Tara",
                                            tint = if (syncState.serverRunning) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.size(8.dp))
                                        Text(
                                            text = "Web QR Tara (Bilgisayar Bağla)",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = if (syncState.serverRunning) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Text(
                                    text = "Bilgisayarınızda yukarıdaki adresi açın, ekrandaki QR kodu okutun — kasa anında açılır.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )

                                // Collapsed legacy toggle (old static QR + 1-tap #key link)
                                Surface(
                                    onClick = { showLegacyQrAndLink = !showLegacyQrAndLink },
                                    modifier = Modifier.testTag("btn_toggle_legacy_qr"),
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.Transparent
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "Link / eski QR göster",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Icon(
                                            imageVector = if (showLegacyQrAndLink) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                AnimatedVisibility(visible = showLegacyQrAndLink) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        if (qrBitmap != null) {
                                            Surface(
                                                modifier = Modifier.testTag("lan_webui_qr_card"),
                                                shape = RoundedCornerShape(16.dp),
                                                color = Color.White
                                            ) {
                                                Image(
                                                    bitmap = qrBitmap.asImageBitmap(),
                                                    contentDescription = "LAN HTTPS Web UI QR Giriş Kodu",
                                                    modifier = Modifier
                                                        .padding(12.dp)
                                                        .size(188.dp)
                                                )
                                            }
                                            Text(
                                                text = "Anahtar #hash içinde yalnızca tarayıcıda kalır. İlk açılışta yerel HTTPS sertifikasını onaylayın.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center
                                            )
                                        }

                                        Surface(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(webUiQrLoginUrl))
                                                onCopyMessage("Tek tıkla giriş linki (#key) kopyalandı")
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("btn_copy_qr_login_link"),
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .minimumInteractiveComponentSize()
                                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Link,
                                                    contentDescription = "Tek Tıkla Giriş Linki",
                                                    tint = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.size(17.dp)
                                                )
                                                Spacer(modifier = Modifier.size(6.dp))
                                                Text(
                                                    text = "Tek Tıkla Giriş Linkini Kopyala",
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Paired & Discovered Devices (Manual Discovery Button — zero startup popups)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Eşleştirilen Cihazlar",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    onClick = onToggleManualDiscovery,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("button_manual_discover_peers"),
                    shape = CircleShape,
                    color = if (syncState.isDiscovering) NetNotOrange else MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (syncState.isDiscovering) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = "Cihaz Ara",
                            tint = if (syncState.isDiscovering) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (syncState.isDiscovering) "Durdur" else "Cihaz Ara / Eşleştir",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (syncState.isDiscovering) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        if (syncState.peers.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Text(
                        text = if (syncState.isDiscovering) {
                            "Aynı ağdaki NetNot cihazları taranıyor..."
                        } else {
                            "Henüz eşleştirilmiş cihaz yok. Yeni cihaz bulmak için 'Cihaz Ara / Eşleştir' veya aşağıdan IP ile bağlanın."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(syncState.peers, key = { "${it.host}:${it.port}" }) { peer ->
                val peerColor = if (peer.vaultMatch == true) PhosphorGreen else NetNotOrange
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (peer.vaultMatch == true) Icons.Filled.VerifiedUser else Icons.Filled.Devices,
                                contentDescription = null,
                                tint = peerColor,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = peer.serviceName,
                                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(peerColor)
                                    )
                                    Text(
                                        text = "${peer.host}:${peer.port}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FiraCodeFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onManualPeerSync(peer.host, peer.port) }) {
                                Icon(
                                    imageVector = Icons.Filled.Sync,
                                    contentDescription = "Eşitle",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = { onRemovePeer(peer.host, peer.port) }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Cihazı Kaldır",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Direct IP Connection
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "IP ile bağlan",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MinimalIpField(
                            value = manualHost,
                            onValueChange = { manualHost = it },
                            placeholder = "192.168.1.42",
                            modifier = Modifier
                                .weight(1.75f)
                                .testTag("manual_peer_ip_input")
                        )
                        MinimalIpField(
                            value = manualPort,
                            onValueChange = { manualPort = it.filter(Char::isDigit).take(5) },
                            placeholder = "8473",
                            modifier = Modifier.weight(0.85f)
                        )
                        val canSync = manualHost.isNotBlank()
                        Surface(
                            onClick = {
                                val portInt = manualPort.toIntOrNull() ?: 8473
                                if (canSync) onManualPeerSync(manualHost.trim(), portInt)
                            },
                            enabled = canSync,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("manual_peer_sync_button"),
                            shape = CircleShape,
                            color = if (canSync) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "Bağlan",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (canSync) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalIpField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FiraCodeFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    maxLines = 1
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FiraCodeFontFamily,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
