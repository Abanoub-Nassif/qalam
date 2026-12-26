package com.inkwell.notes.data

import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The PIN that keeps the notes shut when the phone is handed to someone else.
 *
 * Only a slow hash of the PIN is stored, with its own random salt, so a copy of the settings file
 * does not give the PIN away. PBKDF2 is deliberately slow: guessing a four digit PIN is cheap
 * enough already, and a fast hash would make it free.
 */
object Lock {

    private const val ITERATIONS = 120_000
    private const val BITS = 256

    fun newSalt(): String = ByteArray(16).also { SecureRandom().nextBytes(it) }.let { encode(it) }

    fun hash(pin: String, salt: String): String {
        val spec = PBEKeySpec(pin.toCharArray(), decode(salt), ITERATIONS, BITS)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return encode(key)
    }

    fun matches(pin: String, salt: String, expected: String): Boolean {
        if (salt.isEmpty() || expected.isEmpty()) return false
        val candidate = runCatching { hash(pin, salt) }.getOrNull() ?: return false
        // Constant-time compare: the length is fixed, so a simple loop leaks nothing useful.
        if (candidate.length != expected.length) return false
        var diff = 0
        for (i in candidate.indices) diff = diff or (candidate[i].code xor expected[i].code)
        return diff == 0
    }

    fun acceptable(pin: String): Boolean = pin.length in 4..8 && pin.all { it.isDigit() }

    /** Plain hex, so the stored value does not depend on a Base64 class the phone may not have. */
    private fun encode(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun decode(text: String): ByteArray = runCatching {
        text.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }.getOrElse { ByteArray(0) }
}
