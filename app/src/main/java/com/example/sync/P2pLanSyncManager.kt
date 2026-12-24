package com.example.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.example.data.VaultRepository
import com.example.model.DiscoveredPeer
import com.example.model.SyncBlobDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL

data class P2pSyncState(
    val serverRunning: Boolean = false,
    val webUiEnabled: Boolean = false,
    val localIpAddress: String = "0.0.0.0",
    val port: Int = 8473,
    val isDiscovering: Boolean = false,
    val peers: List<DiscoveredPeer> = emptyList(),
    val statusLine: String = "Hazır",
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
    }

    private val nsdManager: NsdManager? =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private var multicastLock: WifiManager.MulticastLock? = null

    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var registeredServiceName: String? = null

    private val _state = MutableStateFlow(P2pSyncState(localIpAddress = resolveLocalIpv4()))
    val state: StateFlow<P2pSyncState> = _state.asStateFlow()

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

        if (serverSocket == null || serverSocket?.isClosed == true) {
            startEmbeddedServer(port, deviceAlias)
        }

        if (enableP2pDiscovery) {
            acquireMulticastLock()
            registerMdnsService(port, deviceAlias)
            startMdnsDiscovery()
        } else {
            stopMdns()
        }
    }

    fun updateWebUiFlag(enabled: Boolean) {
        _state.value = _state.value.copy(webUiEnabled = enabled)
    }

    fun stop() {
        stopMdns()
        releaseMulticastLock()
        serverJob?.cancel()
        serverJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        } finally {
            serverSocket = null
        }
        _state.value = _state.value.copy(
            serverRunning = false,
            isDiscovering = false,
            hasUnreachablePeer = false,
            statusLine = "Kapalı"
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
                    statusLine = "Bekleniyor"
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
                    anyUnreachable -> "Bazı cihazlara ulaşılamıyor"
                    totalApplied > 0 -> "$totalApplied kayıt eşitlendi"
                    else -> "Güncel"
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
                !reachable -> "Cihaza ulaşılamadı ($cleanHost:$port)"
                applied == 0 -> "Güncel"
                else -> "$applied kayıt eşitlendi"
            }
            val updatedPeers = if (!reachable && _state.value.peers.none { it.host == cleanHost && it.port == port }) {
                _state.value.peers + DiscoveredPeer(
                    serviceName = cleanHost,
                    host = cleanHost,
                    port = port,
                    vaultMatch = null,
                    statusMessage = "Ulaşılamıyor"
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
            withContext(Dispatchers.Main) { onResult(msg) }
        }
    }

    private suspend fun syncWithPeer(host: String, port: Int): Int {
        return try {
            val localFp = repository.crypto.getVaultFingerprint()
            if (localFp.isEmpty()) return -1

            // Step 1: Verify remote vault fingerprint matches our Recovery Phrase key!
            val infoUrl = URL("http://$host:$port/api/v1/info")
            val infoConn = (infoUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 2500
                requestMethod = "GET"
            }
            val infoBody = infoConn.inputStream.bufferedReader().use { it.readText() }
            infoConn.disconnect()

            val infoJson = JSONObject(infoBody)
            val remoteFp = infoJson.optString("fingerprint", "")
            val isMatch = remoteFp.equals(localFp, ignoreCase = true)

            updatePeerStatus(host, port, vaultMatch = isMatch, msg = if (isMatch) "Kasa eşleşti" else "Farklı kurtarma anahtarı")
            if (!isMatch) return -1

            // Step 2: Pull encrypted blobs from peer
            val getConn = (URL("http://$host:$port/api/v1/blobs").openConnection() as HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 4000
                requestMethod = "GET"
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

            val postConn = (URL("http://$host:$port/api/v1/blobs").openConnection() as HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 4000
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            OutputStreamWriter(postConn.outputStream, Charsets.UTF_8).use { it.write(payload) }
            postConn.responseCode
            postConn.disconnect()

            updatePeerStatus(
                host,
                port,
                vaultMatch = true,
                msg = "E2E Eşitlendi",
                syncTime = System.currentTimeMillis()
            )
            applied
        } catch (_: Exception) {
            updatePeerStatus(host, port, vaultMatch = null, msg = "Ulaşılamadı")
            -1
        }
    }

    private fun startEmbeddedServer(port: Int, deviceAlias: String) {
        serverJob?.cancel()
        serverJob = scope.launch(Dispatchers.IO) {
            try {
                val server = ServerSocket(port)
                serverSocket = server
                val boundPort = server.localPort
                _state.value = _state.value.copy(
                    serverRunning = true,
                    port = boundPort,
                    localIpAddress = resolveLocalIpv4(),
                    statusLine = "E2E LAN düğümü aktif :$boundPort"
                )
                while (isActive && !server.isClosed) {
                    val client = try {
                        server.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch { handleClientSocket(client, deviceAlias) }
                }
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    serverRunning = false,
                    statusLine = "Sunucu portu açılamadı: ${e.localizedMessage ?: "Port meşgul"}"
                )
            }
        }
    }

    private suspend fun handleClientSocket(socket: Socket, deviceAlias: String) {
        try {
            socket.soTimeout = 10000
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
            val path = parts.getOrNull(1)?.substringBefore("?") ?: "/"

            val contentLength = lines
                .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                ?.substringAfter(":")
                ?.trim()
                ?.toIntOrNull() ?: 0

            val bodyStr = if (contentLength in 1..2_000_000) {
                val buf = ByteArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val n = input.read(buf, readTotal, contentLength - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                String(buf, 0, readTotal, Charsets.UTF_8)
            } else {
                ""
            }

            val output = socket.getOutputStream()
            when {
                method == "OPTIONS" -> {
                    writeHttpResponse(output, "204 No Content", "text/plain; charset=utf-8", "")
                }

                method == "GET" && path == "/api/v1/info" -> {
                    val resp = JSONObject().apply {
                        put("app", "NetNot")
                        put("protocol", "e2e-aes256gcm-v1")
                        put("device", deviceAlias)
                        put("fingerprint", repository.crypto.getVaultFingerprint())
                    }.toString()
                    writeHttpResponse(output, "200 OK", "application/json; charset=utf-8", resp)
                }

                method == "GET" && path == "/api/v1/blobs" -> {
                    val blobs = repository.exportEncryptedBlobs()
                    val arr = JSONArray()
                    blobs.forEach { arr.put(it.toJsonObject()) }
                    val resp = JSONObject().apply {
                        put("fingerprint", repository.crypto.getVaultFingerprint())
                        put("blobs", arr)
                    }.toString()
                    writeHttpResponse(output, "200 OK", "application/json; charset=utf-8", resp)
                }

                method == "POST" && path == "/api/v1/blobs" -> {
                    val incoming = parseBlobsJson(bodyStr)
                    val applied = repository.mergeRemoteBlobs(incoming)
                    if (applied > 0) {
                        _state.value = _state.value.copy(
                            totalSyncedRecords = _state.value.totalSyncedRecords + applied,
                            lastSyncMillis = System.currentTimeMillis(),
                            statusLine = "Ağdan $applied şifreli kayıt alındı"
                        )
                    }
                    val resp = JSONObject().apply { put("applied", applied) }.toString()
                    writeHttpResponse(output, "200 OK", "application/json; charset=utf-8", resp)
                }

                method == "GET" && (path == "/" || path == "/index.html") -> {
                    if (_state.value.webUiEnabled) {
                        val html = LanWebUiTemplate.buildHtml(
                            deviceAlias = deviceAlias,
                            vaultFingerprint = repository.crypto.getVaultFingerprint().ifEmpty { "LOCKED" }
                        )
                        writeHttpResponse(output, "200 OK", "text/html; charset=utf-8", html)
                    } else {
                        writeHttpResponse(
                            output,
                            "403 Forbidden",
                            "text/plain; charset=utf-8",
                            "NetNot LAN Web UI kapalı. Uygulamadaki P2P & Ağ sekmesinden açabilirsiniz."
                        )
                    }
                }

                else -> {
                    writeHttpResponse(output, "404 Not Found", "text/plain; charset=utf-8", "Not Found")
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

    private fun writeHttpResponse(
        out: java.io.OutputStream,
        status: String,
        contentType: String,
        body: String
    ) {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bodyBytes.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n")
            append("Access-Control-Allow-Headers: Content-Type\r\n")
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
                            // Automatic P2P sync as soon as a peer is discovered!
                            scope.launch(Dispatchers.IO) {
                                syncWithPeer(hostIp, resolved.port)
                            }
                        }
                    })
                } catch (_: Exception) {
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                _state.value = _state.value.copy(
                    peers = _state.value.peers.filterNot { it.serviceName == service.serviceName }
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
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (!ip.startsWith("127.")) return ip
                    }
                }
            }
            "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }
}
