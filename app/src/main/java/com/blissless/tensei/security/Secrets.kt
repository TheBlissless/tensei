package com.blissless.tensei.security

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps secret strings, such as login tokens, in the preferences in a form that can be read
 * only on the device that wrote them. A value is encrypted with a key that the Android
 * Keystore generates and keeps. The key is not copied by a backup or a device transfer, so
 * a restored value cannot be opened and the user signs in again.
 *
 * A value written before this existed is plain. It is still read, and it is stored
 * encrypted the next time it is read. When the Keystore does not work on a device, values
 * are stored there as before, so that signing in keeps working.
 */
private const val SEALED_PREFIX = "enc:"
private const val KEYSTORE = "AndroidKeyStore"
private const val KEY_ALIAS = "tensei_secrets"
private const val AES_GCM = "AES/GCM/NoPadding"

/** Length of the random IV in bytes that AES in GCM mode works with. */
private const val IV_LENGTH = 12

private fun key(): SecretKey? = runCatching {
    val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
    (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return@runCatching it }
    val spec = KeyGenParameterSpec.Builder(
        KEY_ALIAS,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    )
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
        .build()
    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
}.getOrNull()

/** The encrypted form of [plain] with the random IV in front, or null without a key. */
private fun seal(plain: String): String? = runCatching {
    val cipher = Cipher.getInstance(AES_GCM)
    cipher.init(Cipher.ENCRYPT_MODE, key() ?: return null)
    Base64.encodeToString(cipher.iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
}.getOrNull()

/** The plain form of a value made by [seal]; null without the key of this device. */
private fun open(sealed: String): String? = runCatching {
    val bytes = Base64.decode(sealed, Base64.NO_WRAP)
    if (bytes.size <= IV_LENGTH) return null
    val cipher = Cipher.getInstance(AES_GCM)
    cipher.init(Cipher.DECRYPT_MODE, key() ?: return null, GCMParameterSpec(128, bytes, 0, IV_LENGTH))
    String(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH), Charsets.UTF_8)
}.getOrNull()

/**
 * The secret stored under [key]: null when there is none or when it comes from another
 * device and cannot be opened here.
 */
fun SharedPreferences.getSecret(key: String): String? {
    val stored = getString(key, null) ?: return null
    if (stored.startsWith(SEALED_PREFIX)) return open(stored.removePrefix(SEALED_PREFIX))
    // A plain value of an earlier version is stored encrypted from now on.
    val sealed = seal(stored)
    if (sealed != null) edit().putString(key, SEALED_PREFIX + sealed).apply()
    return stored
}

/** Stores [value] under [key] in the encrypted form. */
fun SharedPreferences.Editor.putSecret(key: String, value: String): SharedPreferences.Editor =
    putString(key, seal(value)?.let { SEALED_PREFIX + it } ?: value)
