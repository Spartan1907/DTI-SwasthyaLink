package org.swasthyalink.rural.data

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts message payloads with a key derived from the district passphrase.
 * The message id is bound as additional authenticated data, so a payload cannot be
 * moved onto a different envelope without detection.
 *
 * Pilot-grade: one shared district key. A deployment would need per-device keys,
 * provisioning and rotation (see the deck's "cross-layer controls").
 */
class PayloadCipher(passphrase: String) {
    private val key: SecretKeySpec = run {
        val spec = PBEKeySpec(passphrase.toCharArray(), SALT, ITERATIONS, 256)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        SecretKeySpec(raw, "AES")
    }
    private val random = SecureRandom()

    fun seal(plain: String, aad: String): String {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        c.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + ct, Base64.NO_WRAP)
    }

    fun open(sealed: String, aad: String): String? = try {
        val all = Base64.decode(sealed, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, all, 0, 12))
        c.updateAAD(aad.toByteArray(Charsets.UTF_8))
        String(c.doFinal(all, 12, all.size - 12), Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }

    companion object {
        private val SALT = "SwasthyaLink/district/v1".toByteArray()
        private const val ITERATIONS = 10_000
        const val DEFAULT_PASSPHRASE = "pilot-district-key"
    }
}
