package com.example.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.util.Base64
import com.example.ai.StructuredAiPipeline
import com.example.data.VaultRepository
import com.example.model.DiscoveredPeer
import com.example.model.SyncBlobDto
import com.example.ui.screens.AttachmentImageHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.security.MessageDigest
import java.security.SecureRandom
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

data class P2pSyncState(
    val serverRunning: Boolean = false,
    val isTlsEnabled: Boolean = true,
    val webUiEnabled: Boolean = false,
    val localIpAddress: String = "0.0.0.0",
    val port: Int = 8473,
    val isDiscovering: Boolean = false,
    val peers: List<DiscoveredPeer> = emptyList(),
    val statusLine: String = "Ready",
    val totalSyncedRecords: Int = 0,
    val lastSyncMillis: Long = 0L,
    val hasUnreachablePeer: Boolean = false
)

/**
 * Local-First Automatic P2P LAN Sync & Built-In E2E Web UI Engine.
 *
 * Uses Android NsdManager (`_netnot._tcp.`) to automatically discover other NetNot devices on
 * the same Wi-Fi network, verifies Vault Fingerprint equality, and exchanges exclusively
 * AES-256-GCM encrypted blobs over a lightweight embedded HTTP server (`ServerSocket`).
 */
class P2pLanSyncManager(
    private val context: Context,
    private val repository: VaultRepository,
    private val scope: CoroutineScope
) {
    companion object {
        private const val SERVICE_TYPE = "_netnot._tcp."
        private const val LAN_TOKEN_HEADER = "X-NetNot-Token"
        private const val MAX_JSON_BODY_BYTES = 2_000_000
        private const val MAX_ATTACHMENT_BODY_BYTES = 8 * 1024 * 1024
        private val SAFE_ATTACHMENT_NAME_REGEX = Regex("^[a-zA-Z0-9._-]+$")
        private const val WEB_PAIR_PREFIX = "NNPAIR1"
        private const val WEB_PAIR_TTL_MS = 120_000L
        private const val WEB_PAIR_TTL_SEC = 120
        private const val MAX_WEB_PAIR_SESSIONS = 10
        private val HEX_32_REGEX = Regex("^[0-9a-f]{32}$")
        private val HEX_64_REGEX = Regex("^[0-9a-f]{64}$")
    }

    private data class WebPairSession(
        val sessionId: String,
        val createdAtMs: Long,
        val expiresAtMs: Long,
        @Volatile var status: String = "PENDING",
        @Volatile var encryptedBundle: String? = null
    )

    private val secureRandom = SecureRandom()
    private val webPairSessions = ConcurrentHashMap<String, WebPairSession>()

    private fun pruneExpiredWebPairSessions(nowMs: Long = System.currentTimeMillis()) {
        val it = webPairSessions.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (nowMs >= entry.value.expiresAtMs) {
                it.remove()
            }
        }
    }

    private fun createWebPairSession(): WebPairSession {
        val now = System.currentTimeMillis()
        pruneExpiredWebPairSessions(now)
        while (webPairSessions.size >= MAX_WEB_PAIR_SESSIONS) {
            val oldest = webPairSessions.values.minByOrNull { it.createdAtMs } ?: break
            webPairSessions.remove(oldest.sessionId)
        }
        val idBytes = ByteArray(16)
        secureRandom.nextBytes(idBytes)
        val sessionId = idBytes.joinToString("") { "%02x".format(it) }
        val session = WebPairSession(
            sessionId = sessionId,
            createdAtMs = now,
            expiresAtMs = now + WEB_PAIR_TTL_MS
        )
        webPairSessions[sessionId] = session
        return session
    }

    private fun parseQueryParam(query: String, key: String): String? {
        if (query.isBlank()) return null
        for (pair in query.split("&")) {
            val eq = pair.indexOf('=')
            if (eq <= 0) continue
            val k = pair.substring(0, eq)
            if (k == key) {
                return try {
                    URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
                } catch (_: Exception) {
                    pair.substring(eq + 1)
                }
            }
        }
        return null
    }

    /**
     * Validates a browser-displayed reverse pairing QR (`NNPAIR1|<sessionId>|<secretHex>`),
     * encrypts the vault recovery phrase + LAN auth token + fingerprint with AES-256-GCM using
     * SHA-256("netnot-wpair-v1:" + secretHex), and marks the ephemeral session as APPROVED.
     */
    fun approveWebPairingFromQr(qrContent: String, recoveryPhrase: String): Result<String> {
        return runCatching {
            val trimmed = qrContent.trim()
            val parts = trimmed.split("|")
            require(parts.size == 3 && parts[0] == WEB_PAIR_PREFIX) {
                "Invalid NetNot Web QR code"
            }
            val sessionId = parts[1].trim().lowercase()
            val secretHex = parts[2].trim().lowercase()
            require(HEX_32_REGEX.matches(sessionId) && HEX_64_REGEX.matches(secretHex)) {
                "Invalid QR pairing details"
            }

            val now = System.currentTimeMillis()
            pruneExpiredWebPairSessions(now)
            val session = webPairSessions[sessionId]
                ?: error("QR code expired. Tap 'Generate New QR' in your browser.")
            if (now >= session.expiresAtMs) {
                webPairSessions.remove(sessionId)
                error("QR code expired. Tap 'Generate New QR' in your browser.")
            }
            if (session.status != "PENDING") {
                error("This QR code has already been used.")
            }

            val cleanPhrase = recoveryPhrase.trim()
            require(cleanPhrase.isNotEmpty()) { "Vault is locked: recovery phrase is not ready" }

            val fingerprint = repository.crypto.getVaultFingerprint()
            val token = getLanAuthToken()
            val payloadJson = JSONObject().apply {
                put("phrase", cleanPhrase)
                put("token", token)
                put("fingerprint", fingerprint)
            }.toString()

            val keyBytes = MessageDigest.getInstance("SHA-256")
                .digest("netnot-wpair-v1:$secretHex".toByteArray(Charsets.UTF_8))
            val iv = ByteArray(12)
            secureRandom.nextBytes(iv)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
            val ciphertextWithTag = cipher.doFinal(payloadJson.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + ciphertextWithTag.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ciphertextWithTag, 0, combined, iv.size, ciphertextWithTag.size)
            val encryptedBundle = Base64.encodeToString(combined, Base64.NO_WRAP)

            synchronized(session) {
                if (session.status != "PENDING" || System.currentTimeMillis() >= session.expiresAtMs) {
                    webPairSessions.remove(sessionId)
                    error("QR code expired or already used.")
                }
                session.encryptedBundle = encryptedBundle
                session.status = "APPROVED"
            }
            sessionId
        }
    }

    fun getLanAuthToken(): String = computeLanAuthToken(repository.crypto.getVaultFingerprint())

    private fun computeLanAuthToken(fingerprint: String): String {
        val cleanFp = fingerprint.trim().uppercase()
        if (cleanFp.isEmpty()) return ""
        return repository.crypto.sha256Hex("netnot-lan-v1:$cleanFp").take(24)
    }

    private fun isAuthorized(requestToken: String?): Boolean {
        val expected = getLanAuthToken()
        if (expected.isEmpty() || requestToken.isNullOrBlank()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            requestToken.trim().toByteArray(Charsets.UTF_8)
        )
    }

    private fun sanitizeAttachmentName(rawName: String): String? {
        if (rawName.isBlank() || rawName.length > 128) return null
        if (rawName.contains("..") || rawName.contains("/") || rawName.contains("\\")) return null
        if (!SAFE_ATTACHMENT_NAME_REGEX.matches(rawName)) return null
        return rawName
    }

    private fun detectAttachmentContentType(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return "image/jpeg"
        }
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte()
        ) {
            return "image/png"
        }
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }
        return "application/octet-stream"
    }

    private fun resolveAllowedSameOrigin(origin: String?, host: String?): String? {
        if (origin.isNullOrBlank() || host.isNullOrBlank()) return null
        val trimmedOrigin = origin.trim().removeSuffix("/")
        val trimmedHost = host.trim()
        return if (trimmedOrigin.equals("https://$trimmedHost", ignoreCase = true) ||
            trimmedOrigin.equals("http://$trimmedHost", ignoreCase = true)
        ) {
            trimmedOrigin
        } else {
            null
        }
    }

    private val nsdManager: NsdManager? =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private var multicastLock: WifiManager.MulticastLock? = null

    private val serverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ocrInFlightIds = ConcurrentHashMap.newKeySet<String>()
    private val vaultChangeSeq = AtomicLong(1L)
    private val activeSseCount = AtomicInteger(0)
    private var changeObserverJob: Job? = null
    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var registeredServiceName: String? = null

    private val _state = MutableStateFlow(P2pSyncState(localIpAddress = resolveLocalIpv4()))
    val state: StateFlow<P2pSyncState> = _state.asStateFlow()

    init {
        LanServerForegroundService.onStopRequested = {
            stop()
        }
    }

    fun refreshLocalNetworkStatus() {
        val ip = resolveLocalIpv4()
        val cur = _state.value
        _state.value = cur.copy(localIpAddress = ip)
        if (cur.serverRunning && cur.webUiEnabled) {
            val scheme = if (cur.isTlsEnabled) "https" else "http"
            LanServerForegroundService.startOrUpdate(context, "$scheme://$ip:${cur.port}")
        }
    }

    fun start(port: Int, enableP2pDiscovery: Boolean, enableWebUi: Boolean, deviceAlias: String) {
        val localIp = resolveLocalIpv4()
        _state.value = _state.value.copy(
            localIpAddress = localIp,
            port = port,
            webUiEnabled = enableWebUi
        )

        if (!enableP2pDiscovery && !enableWebUi) {
            stop()
            return
        }

        if (serverSocket == null || serverSocket?.isClosed == true || !_state.value.serverRunning) {
            startEmbeddedServer(port, deviceAlias, keepForeground = enableWebUi)
        } else if (enableWebUi) {
            val scheme = if (_state.value.isTlsEnabled) "https" else "http"
            LanServerForegroundService.startOrUpdate(context, "$scheme://$localIp:${_state.value.port}")
        } else {
            LanServerForegroundService.stop(context)
        }

        // CRITICAL: Never invoke NsdManager.discoverServices() or registerService() at startup,
        // because Android 16+ shows a blocking "Choose a device to connect" system popup.
        // Instead, silently restore previously paired peers and check reachability in the background
        // (green dot when reachable, orange dot when unreachable). Discovery runs ONLY on user tap.
        if (!enableP2pDiscovery) {
            stopManualDiscovery()
        } else {
            scope.launch(Dispatchers.IO) {
                loadSavedPeersIfNeeded()
                val saved = _state.value.peers
                if (saved.isNotEmpty()) {
                    syncAllPeersNow()
                } else {
                    _state.value = _state.value.copy(
                        hasUnreachablePeer = false
                    )
                }
            }
        }
    }

    /**
     * Explicitly triggered ONLY when the user taps "Cihaz Ara / Eşleştir" in Sync settings.
     */
    fun startManualDiscovery(port: Int, deviceAlias: String) {
        val localIp = resolveLocalIpv4()
        _state.value = _state.value.copy(
            localIpAddress = localIp,
            port = port,
            statusLine = "Searching network for devices..."
        )
        if (serverSocket == null || serverSocket?.isClosed == true) {
            startEmbeddedServer(port, deviceAlias, keepForeground = _state.value.webUiEnabled)
        }
        acquireMulticastLock()
        registerMdnsService(port, deviceAlias)
        startMdnsDiscovery()
    }

    fun stopManualDiscovery() {
        stopMdns()
        releaseMulticastLock()
        _state.value = _state.value.copy(
            isDiscovering = false,
            statusLine = if (_state.value.hasUnreachablePeer) "Peer unreachable" else _state.value.statusLine
        )
    }

    fun removeSavedPeer(host: String, port: Int) {
        val remaining = _state.value.peers.filterNot { it.host == host && it.port == port }
        val stillUnreachable = remaining.any { it.vaultMatch != true && it.statusMessage.contains("unreachable", ignoreCase = true) }
        _state.value = _state.value.copy(
            peers = remaining,
            hasUnreachablePeer = stillUnreachable,
            statusLine = if (remaining.isEmpty()) "Ready" else _state.value.statusLine
        )
        persistPeersAsync(remaining)
    }

    fun updateWebUiFlag(enabled: Boolean) {
        _state.value = _state.value.copy(webUiEnabled = enabled)
    }

    fun stop() {
        stopMdns()
        releaseMulticastLock()
        LanServerForegroundService.stop(context)
        webPairSessions.clear()
        serverJob?.cancel()
        serverJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        } finally {
            serverSocket = null
            changeObserverJob?.cancel()
            changeObserverJob = null
        }
        _state.value = _state.value.copy(
            serverRunning = false,
            isDiscovering = false,
            hasUnreachablePeer = false,
            statusLine = "Off"
        )
    }

    /**
     * Triggers an immediate bidirectional E2E sync with all discovered peers on the LAN.
     * Unreachable peers degrade gracefully to an orange indicator without blocking or error spam.
     */
    fun syncAllPeersNow() {
        scope.launch(Dispatchers.IO) {
            val currentPeers = _state.value.peers
            if (currentPeers.isEmpty()) {
                _state.value = _state.value.copy(
                    hasUnreachablePeer = false,
                    statusLine = "Waiting"
                )
                return@launch
            }
            var totalApplied = 0
            var anyUnreachable = false
            for (peer in currentPeers) {
                val res = syncWithPeer(peer.host, peer.port)
                if (res < 0) {
                    anyUnreachable = true
                } else {
                    totalApplied += res
                }
            }
            _state.value = _state.value.copy(
                totalSyncedRecords = _state.value.totalSyncedRecords + totalApplied,
                lastSyncMillis = if (!anyUnreachable || totalApplied > 0) System.currentTimeMillis() else _state.value.lastSyncMillis,
                hasUnreachablePeer = anyUnreachable,
                statusLine = when {
                    anyUnreachable -> "Some devices are unreachable"
                    totalApplied > 0 -> "$totalApplied records synced"
                    else -> "Up to date"
                }
            )
        }
    }

    /**
     * Allows manual direct LAN IP:Port pairing & E2E sync (useful on networks blocking mDNS multicast).
     */
    fun syncManualPeer(host: String, port: Int, onResult: (String) -> Unit) {
        scope.launch(Dispatchers.IO) {
            val cleanHost = host.trim()
            val applied = syncWithPeer(cleanHost, port)
            val reachable = applied >= 0
            val msg = when {
                !reachable -> "Device unreachable ($cleanHost:$port)"
                applied == 0 -> "Up to date"
                else -> "$applied records synced"
            }
            val updatedPeers = if (!reachable && _state.value.peers.none { it.host == cleanHost && it.port == port }) {
                _state.value.peers + DiscoveredPeer(
                    serviceName = cleanHost,
                    host = cleanHost,
                    port = port,
                    vaultMatch = null,
                    statusMessage = "Unreachable"
                )
            } else {
                _state.value.peers
            }
            _state.value = _state.value.copy(
                peers = updatedPeers,
                hasUnreachablePeer = !reachable,
                statusLine = msg,
                lastSyncMillis = if (reachable) System.currentTimeMillis() else _state.value.lastSyncMillis
            )
            persistPeersAsync(updatedPeers)
            withContext(Dispatchers.Main) { onResult(msg) }
        }
    }

    private fun openLanConnection(scheme: String, host: String, port: Int, path: String): HttpURLConnection {
        val conn = URL("$scheme://$host:$port$path").openConnection() as HttpURLConnection
        if (conn is HttpsURLConnection) {
            conn.sslSocketFactory = LanTlsCertificateManager.createLanTrustingSslSocketFactory()
            conn.hostnameVerifier = HostnameVerifier { _, _ -> true }
        }
        return conn
    }

    private suspend fun syncWithPeer(host: String, port: Int): Int {
        val schemes = listOf("https", "http")
        for (scheme in schemes) {
            val res = trySyncWithPeerScheme(scheme, host, port)
            if (res >= -1) return res
        }
        updatePeerStatus(host, port, vaultMatch = null, msg = "Unreachable")
        return -1
    }

    /**
     * Returns >= 0 on success, -1 on vault fingerprint mismatch, -2 on transport failure (try next scheme).
     */
    private suspend fun trySyncWithPeerScheme(scheme: String, host: String, port: Int): Int {
        return try {
            val localFp = repository.crypto.getVaultFingerprint()
            if (localFp.isEmpty()) return -1

            // Step 1: Verify remote vault fingerprint matches our Recovery Phrase key!
            val infoConn = openLanConnection(scheme, host, port, "/api/v1/info").apply {
                connectTimeout = 2500
                readTimeout = 2500
                requestMethod = "GET"
            }
            val infoBody = infoConn.inputStream.bufferedReader().use { it.readText() }
            infoConn.disconnect()

            val infoJson = JSONObject(infoBody)
            val remoteFp = infoJson.optString("fingerprint", "")
            val isMatch = remoteFp.equals(localFp, ignoreCase = true)

            updatePeerStatus(host, port, vaultMatch = isMatch, msg = if (isMatch) "Vault matched" else "Different recovery phrase")
            if (!isMatch) return -1

            val peerToken = computeLanAuthToken(remoteFp)

            // Step 2: Pull encrypted blobs from peer
            val getConn = openLanConnection(scheme, host, port, "/api/v1/blobs").apply {
                connectTimeout = 3000
                readTimeout = 4000
                requestMethod = "GET"
                setRequestProperty(LAN_TOKEN_HEADER, peerToken)
            }
            val pullBody = getConn.inputStream.bufferedReader().use { it.readText() }
            getConn.disconnect()

            val remoteBlobs = parseBlobsJson(pullBody)
            val applied = repository.mergeRemoteBlobs(remoteBlobs)

            // Step 3: Push our encrypted blobs to peer
            val localBlobs = repository.exportEncryptedBlobs()
            val payload = JSONObject().apply {
                val arr = JSONArray()
                localBlobs.forEach { arr.put(it.toJsonObject()) }
                put("blobs", arr)
            }.toString()

            val postConn = openLanConnection(scheme, host, port, "/api/v1/blobs").apply {
                connectTimeout = 3000
                readTimeout = 4000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty(LAN_TOKEN_HEADER, peerToken)
            }
            OutputStreamWriter(postConn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            postConn.responseCode
            postConn.disconnect()

            updatePeerStatus(
                host,
                port,
                vaultMatch = true,
                msg = "E2E Synced (${scheme.uppercase()})",
                syncTime = System.currentTimeMillis()
            )
            applied
        } catch (_: Exception) {
            -2
        }
    }

    private fun startEmbeddedServer(port: Int, deviceAlias: String, keepForeground: Boolean) {
        serverJob?.cancel()
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        changeObserverJob?.cancel()
        changeObserverJob = serverScope.launch {
            runCatching {
                repository.activeItemsFlow.collect {
                    vaultChangeSeq.incrementAndGet()
                }
            }
        }

        serverJob = serverScope.launch {
            val localIp = resolveLocalIpv4()
            try {
                val sslContext = LanTlsCertificateManager.createServerSslContext(context.applicationContext, localIp)
                val sslServer = sslContext.serverSocketFactory.createServerSocket() as SSLServerSocket
                sslServer.reuseAddress = true
                sslServer.bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), port), 50)
                val preferredProtocols = sslServer.supportedProtocols.filter {
                    it == "TLSv1.3" || it == "TLSv1.2"
                }
                if (preferredProtocols.isNotEmpty()) {
                    sslServer.enabledProtocols = preferredProtocols.toTypedArray()
                }
                serverSocket = sslServer
                val boundPort = sslServer.localPort
                val liveIp = resolveLocalIpv4()
                _state.value = _state.value.copy(
                    serverRunning = true,
                    isTlsEnabled = true,
                    port = boundPort,
                    localIpAddress = liveIp,
                    statusLine = "On · Listening on port $boundPort (HTTPS)"
                )
                if (keepForeground || _state.value.webUiEnabled) {
                    LanServerForegroundService.startOrUpdate(context, "https://$liveIp:$boundPort")
                }

                while (isActive && !sslServer.isClosed) {
                    val client = try {
                        sslServer.accept()
                    } catch (e: Exception) {
                        if (!isActive || sslServer.isClosed) break
                        continue
                    }
                    serverScope.launch(Dispatchers.IO) {
                        handleClientSocket(client, deviceAlias)
                    }
                }
            } catch (e: Exception) {
                LanServerForegroundService.stop(context)
                _state.value = _state.value.copy(
                    serverRunning = false,
                    statusLine = "Could not start HTTPS server: ${e.localizedMessage ?: "Port busy"}"
                )
            }
        }
    }

    private suspend fun handleClientSocket(socket: Socket, deviceAlias: String) {
        LanServerForegroundService.touchActivity()
        try {
            socket.soTimeout = 15000
            if (socket is SSLSocket) {
                socket.startHandshake()
            }
            val input = BufferedInputStream(socket.getInputStream())
            val rawHeaderBytes = ByteArrayOutputStream()
            var curr: Int
            var matchCount = 0
            while (input.read().also { curr = it } != -1) {
                rawHeaderBytes.write(curr)
                if ((matchCount == 0 && curr == '\r'.code) ||
                    (matchCount == 1 && curr == '\n'.code) ||
                    (matchCount == 2 && curr == '\r'.code) ||
                    (matchCount == 3 && curr == '\n'.code)
                ) {
                    matchCount++
                    if (matchCount == 4) break
                } else {
                    matchCount = if (curr == '\r'.code) 1 else 0
                }
                if (rawHeaderBytes.size() > 16384) break
            }

            val headerStr = rawHeaderBytes.toString("UTF-8")
            val lines = headerStr.split("\r\n")
            val requestLine = lines.firstOrNull().orEmpty()
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0) ?: "GET"
            val rawTarget = parts.getOrNull(1) ?: "/"
            val path = rawTarget.substringBefore("?")
            val query = rawTarget.substringAfter("?", "")

            val headers = mutableMapOf<String, String>()
            for (i in 1 until lines.size) {
                val line = lines[i]
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
            val requestToken = headers[LAN_TOKEN_HEADER.lowercase()]
                ?: if (path == "/api/v1/events") parseQueryParam(query, "token") else null
            val allowedOrigin = resolveAllowedSameOrigin(headers["origin"], headers["host"])

            val output = socket.getOutputStream()

            if (method == "OPTIONS") {
                writeHttpResponse(output, "204 No Content", "text/plain; charset=utf-8", "", allowedOrigin)
                return
            }

            val requiresAuth = path == "/api/v1/blobs" ||
                path == "/api/v1/events" ||
                path.startsWith("/api/v1/attachments/")
            if (requiresAuth && !isAuthorized(requestToken)) {
                writeHttpResponse(
                    output,
                    "401 Unauthorized",
                    "application/json; charset=utf-8",
                    """{"error":"unauthorized"}""",
                    allowedOrigin
                )
                return
            }

            val isAttachmentUpload = method == "POST" && path.startsWith("/api/v1/attachments/")
            val maxBodyBytes = if (isAttachmentUpload) MAX_ATTACHMENT_BODY_BYTES else MAX_JSON_BODY_BYTES
            val bodyBytes = if (method == "POST") {
                if (contentLength < 0 || contentLength > maxBodyBytes) {
                    writeHttpResponse(
                        output,
                        "413 Payload Too Large",
                        "application/json; charset=utf-8",
                        """{"error":"payload_too_large"}""",
                        allowedOrigin
                    )
                    return
                }
                if (contentLength > 0) {
                    val buf = ByteArray(contentLength)
                    var readTotal = 0
                    while (readTotal < contentLength) {
                        val n = input.read(buf, readTotal, contentLength - readTotal)
                        if (n <= 0) break
                        readTotal += n
                    }
                    if (readTotal == contentLength) buf else buf.copyOf(readTotal)
                } else {
                    ByteArray(0)
                }
            } else {
                ByteArray(0)
            }

            when {
                method == "POST" && path == "/api/v1/web-pair/init" -> {
                    if (!_state.value.webUiEnabled) {
                        writeHttpResponse(
                            output,
                            "403 Forbidden",
                            "application/json; charset=utf-8",
                            """{"error":"web_ui_disabled"}""",
                            allowedOrigin
                        )
                    } else {
                        val session = createWebPairSession()
                        val resp = JSONObject().apply {
                            put("sessionId", session.sessionId)
                            put("expiresInSec", WEB_PAIR_TTL_SEC)
                        }.toString()
                        writeHttpResponse(output, "200 OK", "application/json; charset=utf-8", resp, allowedOrigin)
                    }
                }

                method == "GET" && path == "/api/v1/web-pair/status" -> {
                    if (!_state.value.webUiEnabled) {
                        writeHttpResponse(
                            output,
                            "403 Forbidden",
                            "application/json; charset=utf-8",
                            """{"error":"web_ui_disabled"}""",
                            allowedOrigin
                        )
                    } else {
                        val now = System.currentTimeMillis()
                        pruneExpiredWebPairSessions(now)
                        val sessionId = parseQueryParam(query, "s")?.trim()?.lowercase()
                        val resp = if (sessionId.isNullOrBlank() || !HEX_32_REGEX.matches(sessionId)) {
                            JSONObject().apply { put("status", "EXPIRED") }.toString()
                        } else {
                            val session = webPairSessions[sessionId]
                            if (session == null || now >= session.expiresAtMs) {
                                webPairSessions.remove(sessionId)
                                JSONObject().apply { put("status", "EXPIRED") }.toString()
                            } else if (session.status == "APPROVED") {
                                val consumed = webPairSessions.remove(sessionId)
                                val bundle = consumed?.encryptedBundle
                                if (consumed != null && !bundle.isNullOrBlank() && now < consumed.expiresAtMs) {
                                    JSONObject().apply {
                                        put("status", "APPROVED")
                                        put("encryptedBundle", bundle)
                                    }.toString()
                                } else {
                                    JSONObject().apply { put("status", "EXPIRED") }.toString()
                                }
                            } else {
                                JSONObject().apply { put("status", "PENDING") }.toString()
                            }
                        }
                        writeHttpResponse(output, "200 OK", "application/json; charset=utf-8", resp, allowedOrigin)
                    }
                }

                method == "GET" && path == "/api/v1/info" -> {
                    val resp = JSONObject().apply {
                        put("app", "NetNot")
                        put("protocol", "e2e-aes256gcm-v1")
                        put("device", deviceAlias)
                        put("fingerprint", repository.crypto.getVaultFingerprint())
                    }.toString()
                    writeHttpResponse(output, "200 OK", "application/json; charset=utf-8", resp, allowedOrigin)
                }

                method == "GET" && path == "/api/v1/cert.crt" -> {
                    val certBytes = LanTlsCertificateManager.getCertificateDerBytes(context.applicationContext)
                    if (certBytes == null) {
                        writeHttpResponse(output, "404 Not Found", "text/plain; charset=utf-8", "Certificate unavailable", allowedOrigin)
                    } else {
                        writeHttpBytesResponse(output, "200 OK", "application/x-x509-ca-cert", certBytes, allowedOrigin)
                    }
                }

                method == "GET" && path == "/api/v1/events" -> {
                    handleSseEventsStream(socket, output, allowedOrigin)
                }

                method == "GET" && path == "/api/v1/blobs" -> {
                    val since = parseQueryParam(query, "since")?.trim()?.toLongOrNull() ?: 0L
                    val serverTime = System.currentTimeMillis()
                    val blobs = repository.exportEncryptedBlobs(since)
                    val arr = JSONArray()
                    blobs.forEach { arr.put(it.toJsonObject()) }
                    val resp = JSONObject().apply {
                        put("fingerprint", repository.crypto.getVaultFingerprint())
                        put("serverTime", serverTime)
                        put("blobs", arr)
                    }.toString()
                    writeHttpResponse(output, "200 OK", "application/json; charset=utf-8", resp, allowedOrigin)
                }

                method == "POST" && path == "/api/v1/blobs" -> {
                    val bodyStr = String(bodyBytes, Charsets.UTF_8)
                    val incoming = parseBlobsJson(bodyStr)
                    val applied = repository.mergeRemoteBlobs(incoming)
                    if (applied > 0) {
                        _state.value = _state.value.copy(
                            totalSyncedRecords = _state.value.totalSyncedRecords + applied,
                            lastSyncMillis = System.currentTimeMillis(),
                            statusLine = "Received $applied encrypted records from network"
                        )
                        scheduleBackgroundOcrForRemote(targetIds = incoming.map { it.id }.toSet())
                    }
                    val resp = JSONObject().apply { put("applied", applied) }.toString()
                    writeHttpResponse(output, "200 OK", "application/json; charset=utf-8", resp, allowedOrigin)
                }

                method == "GET" && path.startsWith("/api/v1/attachments/") -> {
                    val rawName = path.removePrefix("/api/v1/attachments/")
                    val safeName = sanitizeAttachmentName(rawName)
                    if (safeName == null) {
                        writeHttpResponse(
                            output,
                            "400 Bad Request",
                            "application/json; charset=utf-8",
                            """{"error":"invalid_name"}""",
                            allowedOrigin
                        )
                        return
                    }
                    val dir = AttachmentImageHelper.attachmentsDir(context)
                    val file = File(dir, safeName)
                    if (file.canonicalFile.parentFile != dir.canonicalFile) {
                        writeHttpResponse(
                            output,
                            "400 Bad Request",
                            "application/json; charset=utf-8",
                            """{"error":"invalid_path"}""",
                            allowedOrigin
                        )
                        return
                    }
                    if (!file.exists() || !file.isFile) {
                        writeHttpResponse(
                            output,
                            "404 Not Found",
                            "application/json; charset=utf-8",
                            """{"error":"not_found"}""",
                            allowedOrigin
                        )
                        return
                    }
                    val fileBytes = file.readBytes()
                    val contentType = detectAttachmentContentType(fileBytes)
                    writeHttpBytesResponse(output, "200 OK", contentType, fileBytes, allowedOrigin)
                }

                method == "POST" && path.startsWith("/api/v1/attachments/") -> {
                    val rawName = path.removePrefix("/api/v1/attachments/")
                    val safeName = sanitizeAttachmentName(rawName)
                    if (safeName == null) {
                        writeHttpResponse(
                            output,
                            "400 Bad Request",
                            "application/json; charset=utf-8",
                            """{"error":"invalid_name"}""",
                            allowedOrigin
                        )
                        return
                    }
                    if (bodyBytes.isEmpty()) {
                        writeHttpResponse(
                            output,
                            "400 Bad Request",
                            "application/json; charset=utf-8",
                            """{"error":"empty_body"}""",
                            allowedOrigin
                        )
                        return
                    }
                    val dir = AttachmentImageHelper.attachmentsDir(context)
                    val targetFile = File(dir, safeName)
                    if (targetFile.canonicalFile.parentFile != dir.canonicalFile) {
                        writeHttpResponse(
                            output,
                            "400 Bad Request",
                            "application/json; charset=utf-8",
                            """{"error":"invalid_path"}""",
                            allowedOrigin
                        )
                        return
                    }
                    val tmpFile = File(dir, ".tmp_$safeName")
                    FileOutputStream(tmpFile).use { fos ->
                        fos.write(bodyBytes)
                        fos.flush()
                    }
                    if (!tmpFile.renameTo(targetFile)) {
                        FileOutputStream(targetFile).use { fos ->
                            fos.write(bodyBytes)
                            fos.flush()
                        }
                        tmpFile.delete()
                    }
                    scheduleBackgroundOcrForRemote(attachmentName = safeName)
                    val resp = JSONObject().apply {
                        put("saved", safeName)
                        put("size", bodyBytes.size)
                    }.toString()
                    writeHttpResponse(output, "200 OK", "application/json; charset=utf-8", resp, allowedOrigin)
                }

                method == "GET" && (path == "/" || path == "/index.html") -> {
                    if (_state.value.webUiEnabled) {
                        val html = LanWebUiTemplate.buildHtml(
                            deviceAlias = deviceAlias,
                            vaultFingerprint = repository.crypto.getVaultFingerprint().ifEmpty { "LOCKED" }
                        )
                        writeHttpResponse(output, "200 OK", "text/html; charset=utf-8", html, allowedOrigin)
                    } else {
                        writeHttpResponse(
                            output,
                            "403 Forbidden",
                            "text/plain; charset=utf-8",
                            "NetNot LAN Web UI is off. You can enable it from the P2P & LAN tab in the app.",
                            allowedOrigin
                        )
                    }
                }

                method == "GET" && path == "/manifest.webmanifest" -> {
                    if (!_state.value.webUiEnabled) {
                        writeHttpResponse(output, "403 Forbidden", "text/plain; charset=utf-8", "Web UI disabled", allowedOrigin)
                    } else {
                        writeHttpResponse(
                            output,
                            "200 OK",
                            "application/manifest+json; charset=utf-8",
                            buildWebManifestJson(),
                            allowedOrigin
                        )
                    }
                }

                method == "GET" && path == "/icon.svg" -> {
                    if (!_state.value.webUiEnabled) {
                        writeHttpResponse(output, "403 Forbidden", "text/plain; charset=utf-8", "Web UI disabled", allowedOrigin)
                    } else {
                        writeHttpResponse(
                            output,
                            "200 OK",
                            "image/svg+xml; charset=utf-8",
                            buildIconSvg(),
                            allowedOrigin
                        )
                    }
                }

                method == "GET" && path == "/sw.js" -> {
                    if (!_state.value.webUiEnabled) {
                        writeHttpResponse(output, "403 Forbidden", "text/plain; charset=utf-8", "Web UI disabled", allowedOrigin)
                    } else {
                        writeHttpResponse(
                            output,
                            "200 OK",
                            "application/javascript; charset=utf-8",
                            buildServiceWorkerJs(),
                            allowedOrigin
                        )
                    }
                }

                method == "GET" && path == "/favicon.ico" -> {
                    writeHttpResponse(output, "204 No Content", "image/x-icon", "", allowedOrigin)
                }

                else -> {
                    writeHttpResponse(output, "404 Not Found", "text/plain; charset=utf-8", "Not Found", allowedOrigin)
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun buildWebManifestJson(): String = """
        {
          "name": "NetNote",
          "short_name": "NetNote",
          "description": "End-to-end encrypted local-first notes",
          "start_url": "/",
          "scope": "/",
          "display": "standalone",
          "background_color": "#0A0A0B",
          "theme_color": "#FF6611",
          "icons": [
            {
              "src": "/icon.svg",
              "sizes": "any",
              "type": "image/svg+xml",
              "purpose": "any maskable"
            }
          ]
        }
    """.trimIndent()

    private fun buildIconSvg(): String = """
        <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512" width="512" height="512">
          <rect width="512" height="512" rx="112" fill="#0A0A0B"/>
          <rect x="20" y="20" width="472" height="472" rx="96" fill="none" stroke="#1E1E24" stroke-width="6"/>
          <g fill="#FF6611">
            <circle cx="136" cy="136" r="21"/>
            <circle cx="136" cy="196" r="21"/>
            <circle cx="136" cy="256" r="21"/>
            <circle cx="136" cy="316" r="21"/>
            <circle cx="136" cy="376" r="21"/>
            <circle cx="196" cy="196" r="21"/>
            <circle cx="256" cy="256" r="21"/>
            <circle cx="316" cy="316" r="21"/>
            <circle cx="376" cy="136" r="21"/>
            <circle cx="376" cy="196" r="21"/>
            <circle cx="376" cy="256" r="21"/>
            <circle cx="376" cy="316" r="21"/>
            <circle cx="376" cy="376" r="21"/>
          </g>
        </svg>
    """.trimIndent()

    private fun buildServiceWorkerJs(): String = """
        const CACHE_NAME = 'netnot-pwa-v1';
        const STATIC_ASSETS = ['/', '/index.html', '/manifest.webmanifest', '/icon.svg'];

        self.addEventListener('install', function(event) {
          event.waitUntil(
            caches.open(CACHE_NAME).then(function(cache) {
              return Promise.all(
                STATIC_ASSETS.map(function(url) {
                  return cache.add(url).catch(function() { return null; });
                })
              );
            }).then(function() {
              return self.skipWaiting();
            })
          );
        });

        self.addEventListener('activate', function(event) {
          event.waitUntil(
            caches.keys().then(function(keys) {
              return Promise.all(
                keys.filter(function(key) { return key !== CACHE_NAME; })
                  .map(function(key) { return caches.delete(key); })
              );
            }).then(function() {
              return self.clients.claim();
            })
          );
        });

        self.addEventListener('fetch', function(event) {
          var req = event.request;
          if (!req || req.method !== 'GET') return;
          var url;
          try {
            url = new URL(req.url);
          } catch (_) {
            return;
          }
          if (url.origin !== self.location.origin) return;
          if (url.pathname === '/sw.js') return;

          // Network-first for API requests; keep encrypted blobs managed in IndexedDB.
          if (url.pathname.indexOf('/api/') === 0) {
            event.respondWith(fetch(req));
            return;
          }

          // Network-first for app shell HTML with offline cache fallback.
          if (url.pathname === '/' || url.pathname === '/index.html') {
            event.respondWith(
              fetch(req).then(function(res) {
                if (res && res.ok) {
                  var copy = res.clone();
                  caches.open(CACHE_NAME).then(function(cache) {
                    cache.put(req, copy).catch(function() {});
                  });
                }
                return res;
              }).catch(function() {
                return caches.match(req).then(function(cached) {
                  return cached || caches.match('/').then(function(r) { return r || caches.match('/index.html'); });
                });
              })
            );
            return;
          }

          // Cache-first for static assets (/manifest.webmanifest, /icon.svg, etc.).
          event.respondWith(
            caches.match(req).then(function(cached) {
              if (cached) return cached;
              return fetch(req).then(function(res) {
                if (res && res.ok) {
                  var copy = res.clone();
                  caches.open(CACHE_NAME).then(function(cache) {
                    cache.put(req, copy).catch(function() {});
                  });
                }
                return res;
              });
            })
          );
        });
    """.trimIndent()

    private fun handleSseEventsStream(socket: Socket, output: java.io.OutputStream, allowedOrigin: String?) {
        if (activeSseCount.incrementAndGet() > 4) {
            activeSseCount.decrementAndGet()
            writeHttpResponse(output, "429 Too Many Requests", "application/json; charset=utf-8", """{"error":"too_many_streams"}""", allowedOrigin)
            return
        }
        try {
            socket.soTimeout = 0
            val sb = StringBuilder()
            sb.append("HTTP/1.1 200 OK\r\n")
            sb.append("Content-Type: text/event-stream; charset=utf-8\r\n")
            sb.append("Cache-Control: no-cache, no-transform\r\n")
            sb.append("Connection: keep-alive\r\n")
            sb.append("X-Accel-Buffering: no\r\n")
            if (!allowedOrigin.isNullOrBlank()) {
                sb.append("Access-Control-Allow-Origin: ").append(allowedOrigin).append("\r\n")
                sb.append("Vary: Origin\r\n")
            }
            sb.append("\r\n")
            output.write(sb.toString().toByteArray(Charsets.UTF_8))
            var lastSent = vaultChangeSeq.get()
            output.write("data: {\"v\":$lastSent}\n\n".toByteArray(Charsets.UTF_8))
            output.flush()
            var lastPingMs = System.currentTimeMillis()
            while (_state.value.serverRunning && !socket.isClosed) {
                Thread.sleep(250)
                val curr = vaultChangeSeq.get()
                val now = System.currentTimeMillis()
                if (curr != lastSent) {
                    lastSent = curr
                    output.write("data: {\"v\":$curr}\n\n".toByteArray(Charsets.UTF_8))
                    output.flush()
                    lastPingMs = now
                } else if (now - lastPingMs >= 15_000L) {
                    output.write(": ping\n\n".toByteArray(Charsets.UTF_8))
                    output.flush()
                    lastPingMs = now
                }
            }
        } catch (_: Exception) {
        } finally {
            activeSseCount.decrementAndGet()
        }
    }

    private fun scheduleBackgroundOcrForRemote(
        targetIds: Set<String> = emptySet(),
        attachmentName: String? = null
    ) {
        if (targetIds.isEmpty() && attachmentName.isNullOrBlank()) return
        scope.launch(Dispatchers.IO) {
            runCatching {
                val allItems = repository.getAllActiveItemsSnapshot()
                val candidates = allItems.filter { item ->
                    if (!item.ocrText.isNullOrBlank()) return@filter false
                    val hasImage = !item.imageFileName.isNullOrBlank() || item.content.contains("![")
                    if (!hasImage) return@filter false
                    val idMatch = targetIds.isNotEmpty() && item.id in targetIds
                    val fileMatch = !attachmentName.isNullOrBlank() && (
                        item.imageFileName == attachmentName ||
                            item.content.contains("($attachmentName)")
                        )
                    idMatch || fileMatch
                }
                for (item in candidates) {
                    if (!ocrInFlightIds.add(item.id)) continue
                    try {
                        StructuredAiPipeline.processSavedItemInBackground(
                            context = context.applicationContext,
                            repository = repository,
                            sourceItem = item,
                            existingItems = allItems,
                            allowAutoTaskPromotion = false
                        )
                    } finally {
                        ocrInFlightIds.remove(item.id)
                    }
                }
            }
        }
    }

    private fun writeHttpResponse(
        out: java.io.OutputStream,
        status: String,
        contentType: String,
        body: String,
        allowedOrigin: String? = null
    ) {
        writeHttpBytesResponse(out, status, contentType, body.toByteArray(Charsets.UTF_8), allowedOrigin)
    }

    private fun writeHttpBytesResponse(
        out: java.io.OutputStream,
        status: String,
        contentType: String,
        bodyBytes: ByteArray,
        allowedOrigin: String? = null
    ) {
        val headers = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            if (!allowedOrigin.isNullOrBlank()) {
                append("Access-Control-Allow-Origin: $allowedOrigin\r\n")
                append("Vary: Origin\r\n")
            }
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type, $LAN_TOKEN_HEADER\r\n")
            append("Cache-Control: no-store, no-cache, must-revalidate, max-age=0\r\n")
            append("Pragma: no-cache\r\n")
            append("Expires: 0\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.UTF_8))
        out.write(bodyBytes)
        out.flush()
    }

    private fun parseBlobsJson(body: String): List<SyncBlobDto> {
        return try {
            val root = JSONObject(body)
            val arr = root.optJSONArray("blobs") ?: return emptyList()
            val list = mutableListOf<SyncBlobDto>()
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { SyncBlobDto.fromJsonObject(it) }?.let { list.add(it) }
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun registerMdnsService(port: Int, deviceAlias: String) {
        val mgr = nsdManager ?: return
        if (registrationListener != null) return
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "NetNot-${deviceAlias.take(12).replace(Regex("[^A-Za-z0-9]"), "")}"
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                registeredServiceName = info.serviceName
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        }
        registrationListener = listener
        try {
            mgr.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    private fun startMdnsDiscovery() {
        val mgr = nsdManager ?: return
        if (discoveryListener != null) return
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _state.value = _state.value.copy(isDiscovering = true)
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (service.serviceName == registeredServiceName) return
                try {
                    @Suppress("DEPRECATION")
                    mgr.resolveService(service, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            @Suppress("DEPRECATION")
                            val hostIp = resolved.host?.hostAddress ?: return
                            if (hostIp == _state.value.localIpAddress) return
                            val peer = DiscoveredPeer(
                                serviceName = resolved.serviceName,
                                host = hostIp,
                                port = resolved.port
                            )
                            val updated = _state.value.peers
                                .filterNot { it.host == hostIp && it.port == resolved.port } + peer
                            _state.value = _state.value.copy(peers = updated)
                            persistPeersAsync(updated)
                            // Automatic P2P sync as soon as a peer is discovered during manual pairing!
                            scope.launch(Dispatchers.IO) {
                                syncWithPeer(hostIp, resolved.port)
                            }
                        }
                    })
                } catch (_: Exception) {
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                // Keep paired peers in list so silent reachability shows orange light instead of disappearing
                _state.value = _state.value.copy(
                    peers = _state.value.peers.map { p ->
                        if (p.serviceName == service.serviceName) p.copy(statusMessage = "Unreachable") else p
                    }
                )
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _state.value = _state.value.copy(isDiscovering = false)
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _state.value = _state.value.copy(isDiscovering = false)
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        discoveryListener = listener
        try {
            mgr.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    private fun stopMdns() {
        val mgr = nsdManager ?: return
        discoveryListener?.let {
            try {
                mgr.stopServiceDiscovery(it)
            } catch (_: Exception) {
            }
        }
        discoveryListener = null
        registrationListener?.let {
            try {
                mgr.unregisterService(it)
            } catch (_: Exception) {
            }
        }
        registrationListener = null
    }

    private fun updatePeerStatus(
        host: String,
        port: Int,
        vaultMatch: Boolean?,
        msg: String,
        syncTime: Long? = null
    ) {
        val current = _state.value.peers
        val exists = current.any { it.host == host && it.port == port }
        val updated = if (exists) {
            current.map { p ->
                if (p.host == host && p.port == port) {
                    p.copy(
                        vaultMatch = vaultMatch ?: p.vaultMatch,
                        statusMessage = msg,
                        lastSyncTimeMillis = syncTime ?: p.lastSyncTimeMillis
                    )
                } else p
            }
        } else {
            current + DiscoveredPeer(
                serviceName = "LAN-$host",
                host = host,
                port = port,
                vaultMatch = vaultMatch,
                lastSyncTimeMillis = syncTime,
                statusMessage = msg
            )
        }
        _state.value = _state.value.copy(peers = updated)
        persistPeersAsync(updated)
    }

    private suspend fun loadSavedPeersIfNeeded() {
        if (_state.value.peers.isNotEmpty()) return
        val rawJson = runCatching { repository.preferences.getCurrentSettings().savedPeersJson }.getOrDefault("[]")
        val arr = runCatching { JSONArray(rawJson) }.getOrDefault(JSONArray())
        val loaded = mutableListOf<DiscoveredPeer>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val host = o.optString("host", "").trim()
            val port = o.optInt("port", 8473)
            if (host.isNotBlank()) {
                loaded.add(
                    DiscoveredPeer(
                        serviceName = o.optString("serviceName", host),
                        host = host,
                        port = port,
                        vaultMatch = null,
                        statusMessage = "Checking"
                    )
                )
            }
        }
        if (loaded.isNotEmpty()) {
            _state.value = _state.value.copy(peers = loaded)
        }
    }

    private fun persistPeersAsync(peers: List<DiscoveredPeer>) {
        scope.launch(Dispatchers.IO) {
            val arr = JSONArray()
            peers.forEach { p ->
                arr.put(
                    JSONObject().apply {
                        put("serviceName", p.serviceName)
                        put("host", p.host)
                        put("port", p.port)
                    }
                )
            }
            runCatching { repository.preferences.savePeersJson(arr.toString()) }
        }
    }

    private fun acquireMulticastLock() {
        try {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (multicastLock == null && wifi != null) {
                multicastLock = wifi.createMulticastLock("netnot_mdns_lock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        } catch (_: Exception) {
        } finally {
            multicastLock = null
        }
    }

    fun resolveLocalIpv4(): String {
        // 1. Prefer active Wi-Fi network IPv4 from ConnectivityManager LinkProperties
        runCatching {
            val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
            if (cm != null) {
                val networks = listOfNotNull(cm.activeNetwork) + cm.allNetworks.toList()
                for (net in networks.distinct()) {
                    val caps = cm.getNetworkCapabilities(net) ?: continue
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    ) {
                        val lp = cm.getLinkProperties(net) ?: continue
                        val ipv4 = lp.linkAddresses
                            .mapNotNull { it.address as? Inet4Address }
                            .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                            ?.hostAddress
                        if (!ipv4.isNullOrBlank()) return ipv4
                    }
                }
            }
        }

        // 2. Fallback to NetworkInterfaces prioritizing wlan/ap/eth interfaces and RFC1918 LAN ranges
        return try {
            val candidates = mutableListOf<Pair<Int, String>>()
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.orEmpty().lowercase()
                if (name.startsWith("tun") || name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("dummy")) {
                    continue
                }
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("127.")) continue
                        val priority = when {
                            name.startsWith("wlan") || name.startsWith("swlan") || name.startsWith("ap") -> 0
                            name.startsWith("eth") -> 1
                            ip.startsWith("192.168.") -> 2
                            ip.startsWith("10.") -> 3
                            else -> 4
                        }
                        candidates.add(priority to ip)
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second ?: "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }
}
