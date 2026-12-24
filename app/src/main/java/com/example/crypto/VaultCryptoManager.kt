package com.example.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/**
 * Zero-knowledge End-to-End Encryption & Hierarchical Key Chain manager.
 *
 * Key hierarchy:
 * 1. Recovery Phrase (12 words) -> Master Key (AES-256-GCM via PBKDF2-HMAC-SHA256, 100k iter).
 *    Used directly for the Personal Space and to seal the user's Root Identity Private Key.
 * 2. Root Identity Key Pair (RSA-2048 OAEP-SHA256).
 *    - Public Key is shared with the server / teammates (`users.public_key`).
 *    - Private Key never leaves the user's authorized devices unencrypted.
 * 3. Per-Space Symmetric Key (`Space_Key`, random 256-bit AES).
 *    - Encrypts `spaces.name_encrypted` and every note/task/timeblock inside that Space.
 *    - Wrapped asymmetrically with each member's Root Public Key (`space_members.encrypted_space_key`).
 *    - Supports instant Key Rotation (`keyVersion + 1`) when a member is revoked.
 */
class VaultCryptoManager {

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEYSTORE_ALIAS = "netnot_device_seal_key_v1"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val RSA_OAEP_TRANSFORMATION = "RSA/ECB/OAEPWithSHA-256AndMGF1Padding"
        private const val GCM_TAG_BITS = 128
        private const val GCM_IV_BYTES = 12
        const val PBKDF2_SALT = "netnot-vault-e2e-v1"
        const val PBKDF2_ITERATIONS = 100_000
    }

    private val secureRandom = SecureRandom()
    @Volatile
    private var activeMasterKey: SecretKey? = null
    @Volatile
    private var activeFingerprint: String = ""
    @Volatile
    private var activeRootPublicKey: PublicKey? = null
    @Volatile
    private var activeRootPrivateKey: PrivateKey? = null
    @Volatile
    private var activeRootPublicKeyBase64: String = ""

    fun isUnlocked(): Boolean = activeMasterKey != null

    fun getVaultFingerprint(): String = activeFingerprint

    /**
     * Exports the active 256-bit AES Master Key in compact URL-safe Base64 (`v1.<b64url>`)
     * strictly for local LAN QR/hash-fragment (`#key=...`) client-side Web UI unlock.
     * Browsers never send URL hash fragments to HTTP/HTTPS servers.
     */
    fun exportWebSessionKeyHashParam(): String? {
        val bytes = activeMasterKey?.encoded ?: return null
        if (bytes.size != 32) return null
        val b64 = Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        return "v1.$b64"
    }

    fun getRootPublicKeyBase64(): String = activeRootPublicKeyBase64

    fun getRootPublicKeyFingerprint(): String {
        val pubBytes = activeRootPublicKey?.encoded ?: return ""
        return computeFingerprint(pubBytes)
    }

    fun hasRootIdentity(): Boolean = activeRootPublicKey != null && activeRootPrivateKey != null

    /**
     * Generates a fresh cryptographically secure 12-word Recovery Phrase.
     */
    fun generateRecoveryPhrase(): String {
        val list = RecoveryWordlist.words
        val chosen = List(12) {
            list[secureRandom.nextInt(list.size)]
        }
        return chosen.joinToString(" ")
    }

    /**
     * Derives the 256-bit AES Master Key from a 12-word recovery phrase and activates it in memory.
     */
    fun unlockWithRecoveryPhrase(rawPhrase: String): String {
        val normalized = RecoveryWordlist.normalizePhrase(rawPhrase)
        require(RecoveryWordlist.isValidPhrase(normalized)) {
            "Geçersiz 12 kelimelik kurtarma anahtarı"
        }
        val keyBytes = deriveMasterKeyBytes(normalized)
        val secretKey = SecretKeySpec(keyBytes, "AES")
        activeMasterKey = secretKey
        activeFingerprint = computeFingerprint(keyBytes)
        return activeFingerprint
    }

    /**
     * Derives a 256-bit key using PBKDF2WithHmacSHA256.
     */
    fun deriveMasterKeyBytes(normalizedPhrase: String): ByteArray {
        return deriveKeyWithSalt(normalizedPhrase, PBKDF2_SALT, PBKDF2_ITERATIONS)
    }

    fun deriveKeyWithSalt(secret: String, salt: String, iterations: Int = 50_000): ByteArray {
        val spec = PBEKeySpec(
            secret.toCharArray(),
            salt.toByteArray(Charsets.UTF_8),
            iterations,
            256
        )
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    fun computeFingerprint(keyBytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(keyBytes)
        return digest.take(8).joinToString("") { "%02x".format(it) }.uppercase()
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    // --- Personal / Master Key AES-256-GCM ---

    fun encryptPayload(plaintext: String): String {
        val key = activeMasterKey ?: error("Kasa kilitli: aktif anahtar yok")
        return encryptWithKey(key, plaintext)
    }

    fun decryptPayload(encodedBlob: String): String? {
        val key = activeMasterKey ?: return null
        return decryptWithKey(key, encodedBlob)
    }

    // --- Per-Space Symmetric Key AES-256-GCM ---

    fun generateSpaceKeyBytes(): ByteArray {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return bytes
    }

    fun encryptWithKeyBytes(keyBytes: ByteArray, plaintext: String): String {
        return encryptWithKey(SecretKeySpec(keyBytes, "AES"), plaintext)
    }

    fun decryptWithKeyBytes(keyBytes: ByteArray, encodedBlob: String): String? {
        return decryptWithKey(SecretKeySpec(keyBytes, "AES"), encodedBlob)
    }

    private fun encryptWithKey(key: SecretKey, plaintext: String): String {
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertextWithTag = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + ciphertextWithTag.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(ciphertextWithTag, 0, combined, iv.size, ciphertextWithTag.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decryptWithKey(key: SecretKey, encodedBlob: String): String? {
        return try {
            val combined = Base64.decode(encodedBlob, Base64.NO_WRAP)
            if (combined.size <= GCM_IV_BYTES + 16) return null
            val iv = combined.copyOfRange(0, GCM_IV_BYTES)
            val cipherBytes = combined.copyOfRange(GCM_IV_BYTES, combined.size)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(cipherBytes)
            String(plainBytes, Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    // --- Root Identity Asymmetric Key Pair (RSA-2048 OAEP-SHA256) ---

    /**
     * Generates a fresh RSA-2048 Root Identity Key Pair for asymmetric Space Key sharing.
     * Returns Pair(publicKeyBase64, privateKeyEncryptedWithMasterKey).
     */
    fun generateAndActivateRootIdentity(): Pair<String, String> {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, secureRandom)
        val pair: KeyPair = kpg.generateKeyPair()
        activeRootPublicKey = pair.public
        activeRootPrivateKey = pair.private
        val pubB64 = Base64.encodeToString(pair.public.encoded, Base64.NO_WRAP)
        val privB64 = Base64.encodeToString(pair.private.encoded, Base64.NO_WRAP)
        activeRootPublicKeyBase64 = pubB64
        val encryptedPriv = encryptPayload(privB64)
        return pubB64 to encryptedPriv
    }

    /**
     * Restores the active Root Identity Key Pair from Base64 public key + Master-Key-encrypted private key.
     */
    fun restoreRootIdentity(publicKeyBase64: String, encryptedPrivateKeyBlob: String): Boolean {
        return try {
            val pubBytes = Base64.decode(publicKeyBase64, Base64.NO_WRAP)
            val privB64 = decryptPayload(encryptedPrivateKeyBlob) ?: return false
            val privBytes = Base64.decode(privB64, Base64.NO_WRAP)
            val kf = KeyFactory.getInstance("RSA")
            activeRootPublicKey = kf.generatePublic(X509EncodedKeySpec(pubBytes))
            activeRootPrivateKey = kf.generatePrivate(PKCS8EncodedKeySpec(privBytes))
            activeRootPublicKeyBase64 = publicKeyBase64
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Generates a fresh simulated teammate keypair (e.g. for local multi-user E2E testing or escrow).
     * Returns Pair(publicKeyBase64, privateKeyBase64).
     */
    fun generateEphemeralMemberPublicKeyPair(): Pair<String, String> {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048, secureRandom)
        val pair = kpg.generateKeyPair()
        return Base64.encodeToString(pair.public.encoded, Base64.NO_WRAP) to
            Base64.encodeToString(pair.private.encoded, Base64.NO_WRAP)
    }

    /**
     * Encrypts (wraps) a 256-bit `Space_Key` with a recipient's Root Public Key using RSA-OAEP-SHA256.
     * The resulting blob can only be opened by the recipient's matching Private Key.
     */
    fun wrapSpaceKeyForPublicKey(spaceKeyBytes: ByteArray, recipientPublicKeyBase64: String): String {
        val pubBytes = Base64.decode(recipientPublicKeyBase64, Base64.NO_WRAP)
        val kf = KeyFactory.getInstance("RSA")
        val recipientPub = kf.generatePublic(X509EncodedKeySpec(pubBytes))
        val oaepParams = OAEPParameterSpec(
            "SHA-256",
            "MGF1",
            MGF1ParameterSpec.SHA256,
            PSource.PSpecified.DEFAULT
        )
        val cipher = Cipher.getInstance(RSA_OAEP_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, recipientPub, oaepParams)
        val wrapped = cipher.doFinal(spaceKeyBytes)
        return Base64.encodeToString(wrapped, Base64.NO_WRAP)
    }

    /**
     * Decrypts (unwraps) an `encrypted_space_key` envelope using the active device's Root Private Key.
     */
    fun unwrapSpaceKeyForActiveUser(encryptedSpaceKeyBase64: String): ByteArray? {
        val priv = activeRootPrivateKey ?: return null
        return try {
            val wrapped = Base64.decode(encryptedSpaceKeyBase64, Base64.NO_WRAP)
            val oaepParams = OAEPParameterSpec(
                "SHA-256",
                "MGF1",
                MGF1ParameterSpec.SHA256,
                PSource.PSpecified.DEFAULT
            )
            val cipher = Cipher.getInstance(RSA_OAEP_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, priv, oaepParams)
            cipher.doFinal(wrapped)
        } catch (_: Exception) {
            null
        }
    }

    // --- One-Time PIN-Protected Multi-Device Linking Token ---

    fun generateSixDigitPin(): String {
        return "%06d".format(secureRandom.nextInt(1_000_000))
    }

    fun sealPairingBundle(payloadJson: String, pin: String): String {
        val salt = "netnot-device-link-v1"
        val keyBytes = deriveKeyWithSalt(pin.trim(), salt, 40_000)
        return "NNLINK1:" + encryptWithKeyBytes(keyBytes, payloadJson)
    }

    fun unsealPairingBundle(token: String, pin: String): String? {
        if (!token.startsWith("NNLINK1:")) return null
        val salt = "netnot-device-link-v1"
        val keyBytes = deriveKeyWithSalt(pin.trim(), salt, 40_000)
        return decryptWithKeyBytes(keyBytes, token.removePrefix("NNLINK1:"))
    }

    // --- Android Keystore Sealing for Device-Local Persistence ---

    fun sealPhraseForDeviceStorage(phrase: String): String {
        return try {
            val keystoreKey = getOrCreateDeviceKeystoreKey()
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, keystoreKey)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(phrase.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + encrypted.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
            "KS1:" + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Exception) {
            "RAW:" + Base64.encodeToString(phrase.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    fun unsealPhraseFromDeviceStorage(sealedValue: String): String? {
        return try {
            when {
                sealedValue.startsWith("KS1:") -> {
                    val data = Base64.decode(sealedValue.removePrefix("KS1:"), Base64.NO_WRAP)
                    val ivLen = data[0].toInt() and 0xFF
                    val iv = data.copyOfRange(1, 1 + ivLen)
                    val encrypted = data.copyOfRange(1 + ivLen, data.size)
                    val keystoreKey = getOrCreateDeviceKeystoreKey()
                    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
                    cipher.init(Cipher.DECRYPT_MODE, keystoreKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                    String(cipher.doFinal(encrypted), Charsets.UTF_8)
                }
                sealedValue.startsWith("RAW:") -> {
                    String(Base64.decode(sealedValue.removePrefix("RAW:"), Base64.NO_WRAP), Charsets.UTF_8)
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getOrCreateDeviceKeystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEYSTORE_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
