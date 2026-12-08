package com.bluelink.voice.security

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.ceil

/**
 * RFC 5869 HMAC-based Extract-and-Expand Key Derivation Function (HKDF) using SHA-256.
 */
object HKDF {

    private const val HMAC_ALGORITHM = "HmacSHA256"
    private const val HASH_LEN = 32 // SHA-256 output length in bytes

    /**
     * Extracts a pseudorandom key (PRK) from optional salt and input keying material (IKM).
     */
    fun extract(salt: ByteArray?, ikm: ByteArray): ByteArray {
        val effectiveSalt = if (salt == null || salt.isEmpty()) {
            ByteArray(HASH_LEN) // Default to zeros
        } else {
            salt
        }
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(effectiveSalt, HMAC_ALGORITHM))
        return mac.doFinal(ikm)
    }

    /**
     * Expands a pseudorandom key (PRK) into output keying material (OKM) of desired length.
     */
    fun expand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        val n = ceil(length.toDouble() / HASH_LEN.toDouble()).toInt()
        require(n <= 255) { "Requested HKDF output length exceeds 255 * HashLen" }

        val okm = ByteArray(length)
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(prk, HMAC_ALGORITHM))

        var t = ByteArray(0)
        var offset = 0

        for (i in 1..n) {
            mac.update(t)
            mac.update(info)
            mac.update(i.toByte())
            t = mac.doFinal()

            val bytesToCopy = minOf(HASH_LEN, length - offset)
            System.arraycopy(t, 0, okm, offset, bytesToCopy)
            offset += bytesToCopy
        }

        return okm
    }

    /**
     * Convenience method combining extract and expand.
     */
    fun deriveKey(
        salt: ByteArray?,
        ikm: ByteArray,
        info: ByteArray,
        length: Int
    ): ByteArray {
        val prk = extract(salt, ikm)
        return expand(prk, info, length)
    }
}
