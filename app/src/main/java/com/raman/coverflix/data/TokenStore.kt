package com.raman.coverflix.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM with a key that lives in the Android Keystore (it never leaves secure hardware / the TEE and can't be
 * read by backups or other apps). Used for OAuth access / refresh tokens and the PKCE verifier. No extra dependency.
 *
 * Fails closed: if encryption is impossible on a device, nothing is stored (the user just signs in again next launch)
 * rather than falling back to plain text. Tokens are never logged.
 */
internal object TokenStore {
    private const val TAG = "TokenStore"
    private const val ALIAS = "coverflix_tracker_tokens_v1"
    private const val PREFIX = "enc1:"
    private const val GCM_IV_BYTES = 12

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    /** Encrypted, Base64 text, or null when this device can't encrypt. */
    fun encrypt(plain: String): String? = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
        PREFIX + Base64.encodeToString(out, Base64.NO_WRAP)
    } catch (e: Exception) {
        Log.w(TAG, "encrypt failed: ${e.javaClass.simpleName}")
        null
    }

    /**
     * Plain text for [stored]. Text written before encryption existed (no prefix) is returned as is so old installs
     * keep their session; the caller re-saves it encrypted. Null when it can't be decrypted (e.g. restored to a new
     * device, where the Keystore key doesn't exist): treated as signed out.
     */
    fun decrypt(stored: String): String? {
        if (!stored.startsWith(PREFIX)) return stored
        return try {
            val raw = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, GCM_IV_BYTES))
            String(c.doFinal(raw, GCM_IV_BYTES, raw.size - GCM_IV_BYTES), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w(TAG, "decrypt failed: ${e.javaClass.simpleName}")
            null
        }
    }

    fun isEncrypted(stored: String) = stored.startsWith(PREFIX)
}
