package com.music.hellomusic.ui.tv.auth

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Opens what the phone sealed with the code on the TV's screen.
 *
 * The phone's half is JavaScript on a plain-http page, where browsers withhold
 * their own cryptography, so both halves are built from the one primitive small
 * enough to write out there, HMAC-SHA256: PBKDF2 turns the code into two keys,
 * the first makes a keystream (HMAC in counter mode) and the second a tag over
 * the nonce and the ciphertext, checked before anything is decrypted.
 */
internal class TvSignInSeal(
    val code: String = newCode(),
    saltBytes: ByteArray = ByteArray(16).also(random::nextBytes),
) {
    val salt: String = saltBytes.toHex()

    /** In fours, which is how people read a code across a room. */
    val displayCode: String = code.chunked(4).joinToString("-")

    private val keys: ByteArray by lazy {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(code.toCharArray(), saltBytes, ROUNDS, 512)).encoded
    }

    fun open(nonceHex: String, sealedHex: String, tagHex: String): String? {
        val nonce = nonceHex.fromHex()?.takeIf { it.size == 16 } ?: return null
        val sealed = sealedHex.fromHex() ?: return null
        val tag = tagHex.fromHex() ?: return null
        if (!MessageDigest.isEqual(hmac(keys.copyOfRange(32, 64), nonce + sealed), tag)) return null
        val key = keys.copyOfRange(0, 32)
        for (start in sealed.indices step 32) {
            val block = hmac(key, nonce + (start / 32).toBytes())
            for (i in start until minOf(start + 32, sealed.size)) {
                sealed[i] = (sealed[i].toInt() xor block[i - start].toInt()).toByte()
            }
        }
        return String(sealed, Charsets.UTF_8)
    }

    companion object {
        const val ROUNDS = 10_000
        private val random = SecureRandom()

        // No 0/O or 1/I/L to mix up. Twelve of these are 59 bits: far past
        // guessing at the TV, and with PBKDF2 past guessing from a recording.
        private const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"

        private fun newCode(): String = String(CharArray(12) { ALPHABET[random.nextInt(ALPHABET.length)] })

        private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
            Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

        private fun Int.toBytes() = byteArrayOf((this ushr 24).toByte(), (this ushr 16).toByte(), (this ushr 8).toByte(), toByte())

        private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }

        private fun String.fromHex(): ByteArray? {
            if (length % 2 != 0) return null
            return ByteArray(length / 2) { i ->
                val high = Character.digit(this[2 * i], 16)
                val low = Character.digit(this[2 * i + 1], 16)
                if (high < 0 || low < 0) return null
                (high * 16 + low).toByte()
            }
        }
    }
}
