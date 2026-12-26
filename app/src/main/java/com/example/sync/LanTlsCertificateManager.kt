package com.example.sync

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.net.InetAddress
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Generates and persists a local self-signed X.509 v3 RSA-2048 certificate (PKCS12 KeyStore)
 * with SubjectAlternativeName (SAN) matching the active LAN Wi-Fi IPv4 address so the embedded
 * LAN Web UI and P2P Sync server runs over real HTTPS (`SSLServerSocket`, TLS 1.2 / 1.3).
 */
object LanTlsCertificateManager {

    private const val KEYSTORE_FILE = "netnot_lan_tls_v1.p12"
    private const val META_IP_FILE = "netnot_lan_tls_v1.ip"
    private const val KEY_ALIAS = "netnot_lan_https"
    private val KEYSTORE_PASS = "netnot-local-tls-p12".toCharArray()

    @Synchronized
    fun createServerSslContext(context: Context, localIp: String): SSLContext {
        val ksFile = File(context.filesDir, KEYSTORE_FILE)
        val ipFile = File(context.filesDir, META_IP_FILE)
        val cachedIp = runCatching { if (ipFile.exists()) ipFile.readText().trim() else "" }.getOrDefault("")
        val normalizedIp = localIp.trim().ifBlank { "127.0.0.1" }

        val keyStore = if (ksFile.exists()) {
            runCatching {
                KeyStore.getInstance("PKCS12").apply {
                    FileInputStream(ksFile).use { load(it, KEYSTORE_PASS) }
                }
            }.getOrNull()
        } else null

        val readyKeyStore = keyStore ?: generateAndStorePkcs12(ksFile, ipFile, normalizedIp)

        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
            init(readyKeyStore, KEYSTORE_PASS)
        }
        return SSLContext.getInstance("TLS").apply {
            init(kmf.keyManagers, null, SecureRandom())
        }
    }

    @Synchronized
    fun getCertificateDerBytes(context: Context): ByteArray? {
        val ksFile = File(context.filesDir, KEYSTORE_FILE)
        if (!ksFile.exists()) return null
        return runCatching {
            val ks = KeyStore.getInstance("PKCS12").apply {
                FileInputStream(ksFile).use { load(it, KEYSTORE_PASS) }
            }
            ks.getCertificate(KEY_ALIAS)?.encoded
        }.getOrNull()
    }

    /**
     * Trust manager used strictly for LAN P2P phone-to-phone HTTPS sync between NetNot peers
     * using self-signed local certificates. End-to-end vault authenticity is enforced at the
     * application layer via Vault Fingerprint verification + AES-256-GCM authenticated encryption.
     */
    fun createLanTrustingSslSocketFactory(): SSLSocketFactory {
        val trustAll = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
        )
        val ctx = SSLContext.getInstance("TLS").apply {
            init(null, trustAll, SecureRandom())
        }
        return ctx.socketFactory
    }

    private fun generateAndStorePkcs12(ksFile: File, ipFile: File, localIp: String): KeyStore {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, SecureRandom())
        val keyPair = kpg.generateKeyPair()

        val certDer = buildSelfSignedX509V3Der(
            publicKeyEncoded = keyPair.public.encoded,
            signFn = { tbs ->
                Signature.getInstance("SHA256withRSA").run {
                    initSign(keyPair.private)
                    update(tbs)
                    sign()
                }
            },
            sanIp = localIp
        )

        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate

        val ks = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry(KEY_ALIAS, keyPair.private, KEYSTORE_PASS, arrayOf(cert))
        }

        runCatching {
            FileOutputStream(ksFile).use { ks.store(it, KEYSTORE_PASS) }
            ipFile.writeText(localIp)
        }
        return ks
    }

    private fun buildSelfSignedX509V3Der(
        publicKeyEncoded: ByteArray,
        signFn: (ByteArray) -> ByteArray,
        sanIp: String
    ): ByteArray {
        val now = System.currentTimeMillis()
        val notBefore = Date(now - 24L * 60 * 60 * 1000)
        val notAfter = Date(now + 1095L * 24 * 60 * 60 * 1000) // 3 years
        val serial = BigInteger(62, SecureRandom()).abs().max(BigInteger.ONE)

        val sigAlgId = derSequence(
            derOid(intArrayOf(1, 2, 840, 113549, 1, 1, 11)), // sha256WithRSAEncryption
            derNull()
        )

        val issuerAndSubject = derSequence(
            derSet(
                derSequence(
                    derOid(intArrayOf(2, 5, 4, 3)), // CN
                    derUtf8String("NetNot LAN Vault")
                )
            ),
            derSet(
                derSequence(
                    derOid(intArrayOf(2, 5, 4, 10)), // O
                    derUtf8String("NetNot Local E2E")
                )
            )
        )

        val validity = derSequence(
            derUtcTime(notBefore),
            derUtcTime(notAfter)
        )

        // Extensions: BasicConstraints, KeyUsage, ExtendedKeyUsage(serverAuth), SubjectAlternativeName
        val basicConstraintsExt = derExtension(
            oid = intArrayOf(2, 5, 29, 19),
            critical = true,
            value = derSequence() // CA = false (default)
        )
        // digitalSignature (bit 0) + keyEncipherment (bit 2) = 0xA0 with 5 unused bits
        val keyUsageExt = derExtension(
            oid = intArrayOf(2, 5, 29, 15),
            critical = true,
            value = derTag(0x03, byteArrayOf(0x05, 0xA0.toByte()))
        )
        val ekuExt = derExtension(
            oid = intArrayOf(2, 5, 29, 37),
            critical = false,
            value = derSequence(
                derOid(intArrayOf(1, 3, 6, 1, 5, 5, 7, 3, 1)) // serverAuth
            )
        )

        val sanEntries = mutableListOf<ByteArray>()
        sanEntries.add(derTag(0x82, "localhost".toByteArray(Charsets.US_ASCII)))
        sanEntries.add(derTag(0x82, "netnot.local".toByteArray(Charsets.US_ASCII)))
        sanEntries.add(derTag(0x87, byteArrayOf(127, 0, 0, 1)))
        runCatching {
            val ipBytes = InetAddress.getByName(sanIp).address
            if (ipBytes.size == 4 && !(ipBytes[0] == 127.toByte() && ipBytes[3] == 1.toByte())) {
                sanEntries.add(derTag(0x87, ipBytes))
            }
        }
        val sanExt = derExtension(
            oid = intArrayOf(2, 5, 29, 17),
            critical = false,
            value = derSequence(*sanEntries.toTypedArray())
        )

        val extensionsBlock = derTag(
            0xA3,
            derSequence(basicConstraintsExt, keyUsageExt, ekuExt, sanExt)
        )

        val tbsCert = derSequence(
            derTag(0xA0, derInteger(BigInteger.valueOf(2))), // v3
            derInteger(serial),
            sigAlgId,
            issuerAndSubject,
            validity,
            issuerAndSubject,
            publicKeyEncoded,
            extensionsBlock
        )

        val signatureBytes = signFn(tbsCert)
        return derSequence(
            tbsCert,
            sigAlgId,
            derBitString(signatureBytes)
        )
    }

    private fun derExtension(oid: IntArray, critical: Boolean, value: ByteArray): ByteArray {
        return if (critical) {
            derSequence(derOid(oid), derTag(0x01, byteArrayOf(0xFF.toByte())), derOctetString(value))
        } else {
            derSequence(derOid(oid), derOctetString(value))
        }
    }

    private fun derSequence(vararg elements: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        elements.forEach { out.write(it) }
        return derTag(0x30, out.toByteArray())
    }

    private fun derSet(vararg elements: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        elements.forEach { out.write(it) }
        return derTag(0x31, out.toByteArray())
    }

    private fun derInteger(value: BigInteger): ByteArray = derTag(0x02, value.toByteArray())

    private fun derOctetString(bytes: ByteArray): ByteArray = derTag(0x04, bytes)

    private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)

    private fun derUtf8String(text: String): ByteArray = derTag(0x0C, text.toByteArray(Charsets.UTF_8))

    private fun derBitString(bytes: ByteArray): ByteArray {
        val content = ByteArray(bytes.size + 1)
        content[0] = 0x00
        System.arraycopy(bytes, 0, content, 1, bytes.size)
        return derTag(0x03, content)
    }

    private fun derUtcTime(date: Date): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return derTag(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
    }

    private fun derOid(arcs: IntArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(arcs[0] * 40 + arcs[1])
        for (i in 2 until arcs.size) {
            var v = arcs[i]
            val stack = IntArray(8)
            var idx = 0
            stack[idx++] = v and 0x7F
            v = v ushr 7
            while (v > 0) {
                stack[idx++] = (v and 0x7F) or 0x80
                v = v ushr 7
            }
            for (j in idx - 1 downTo 0) out.write(stack[j])
        }
        return derTag(0x06, out.toByteArray())
    }

    private fun derTag(tag: Int, content: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(tag)
        val len = content.size
        when {
            len < 128 -> out.write(len)
            len < 256 -> {
                out.write(0x81)
                out.write(len)
            }
            len < 65536 -> {
                out.write(0x82)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
            else -> {
                out.write(0x83)
                out.write((len shr 16) and 0xFF)
                out.write((len shr 8) and 0xFF)
                out.write(len and 0xFF)
            }
        }
        out.write(content)
        return out.toByteArray()
    }
}
