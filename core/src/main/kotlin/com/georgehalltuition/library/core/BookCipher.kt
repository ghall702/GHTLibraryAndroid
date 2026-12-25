package com.georgehalltuition.library.core

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The `.ghl` container.
 *
 * ```
 * "GHL1" | fileId(16) | chunkSize u32 | plainLength u64 | chunkCount u32
 * repeat: nonce(12) | ciphertext | tag(16)
 * ```
 *
 * AES-256-GCM, a fresh random nonce per chunk. Each chunk's AAD is the whole header plus
 * its index, so chunks can't be reordered, dropped, truncated, or spliced from another file.
 */
object BookCipher {
    const val KEY_BYTES = 32
    const val CHUNK_SIZE = 1 shl 20
    private const val NONCE = 12
    private const val TAG_BITS = 128
    private const val HEADER = 4 + 16 + 4 + 8 + 4
    private val MAGIC = "GHL1".toByteArray()

    class DamagedException : IOException("The saved copy of this book is damaged.")

    fun encrypt(
        plain: ByteArray,
        key: ByteArray,
        out: OutputStream,
        chunkSize: Int = CHUNK_SIZE,
        random: SecureRandom = SecureRandom(),
    ) {
        require(key.size == KEY_BYTES) { "Expected a 256-bit key" }
        require(plain.isNotEmpty() && chunkSize > 0)
        val count = chunksFor(plain.size.toLong(), chunkSize)
        val header = ByteBuffer.allocate(HEADER)
            .put(MAGIC)
            .put(ByteArray(16).also(random::nextBytes))
            .putInt(chunkSize).putLong(plain.size.toLong()).putInt(count.toInt())
            .array()
        val spec = SecretKeySpec(key, "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val data = DataOutputStream(out)
        data.write(header)
        for (i in 0 until count.toInt()) {
            val nonce = ByteArray(NONCE).also(random::nextBytes)
            cipher.init(Cipher.ENCRYPT_MODE, spec, GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(aad(header, i))
            val start = i * chunkSize
            data.write(nonce)
            data.write(cipher.doFinal(plain, start, minOf(chunkSize, plain.size - start)))
        }
        data.flush()
    }

    /** Decrypts into memory. Any change to the file, however small, throws [DamagedException]. */
    fun decrypt(input: InputStream, key: ByteArray): ByteArray {
        require(key.size == KEY_BYTES) { "Expected a 256-bit key" }
        val data = DataInputStream(input)
        var plain: ByteArray? = null
        try {
            val header = ByteArray(HEADER).also(data::readFully)
            val b = ByteBuffer.wrap(header)
            if (!ByteArray(4).also { b.get(it) }.contentEquals(MAGIC)) throw DamagedException()
            b.position(4 + 16)
            val chunkSize = b.getInt()
            val length = b.getLong()
            val count = b.getInt()
            if (chunkSize !in 1..(16 shl 20) || length !in 1L..(Int.MAX_VALUE - 16L) ||
                count.toLong() != chunksFor(length, chunkSize)
            ) {
                throw DamagedException()
            }
            val spec = SecretKeySpec(key, "AES")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val nonce = ByteArray(NONCE)
            var sealed = ByteArray(0)
            for (i in 0 until count) {
                val start = i.toLong() * chunkSize
                val size = minOf(chunkSize.toLong(), length - start).toInt()
                data.readFully(nonce)
                if (sealed.size != size + TAG_BITS / 8) sealed = ByteArray(size + TAG_BITS / 8)
                data.readFully(sealed)
                cipher.init(Cipher.DECRYPT_MODE, spec, GCMParameterSpec(TAG_BITS, nonce))
                cipher.updateAAD(aad(header, i))
                val chunk = cipher.doFinal(sealed)
                // The header is authenticated by the first chunk, so the length can be trusted here.
                val target = plain ?: ByteArray(length.toInt()).also { plain = it }
                chunk.copyInto(target, start.toInt())
                chunk.fill(0)
            }
            if (data.read() != -1) throw DamagedException()
            return plain!!
        } catch (e: Exception) {
            plain?.fill(0)
            if (e is GeneralSecurityException || e is IOException) throw DamagedException()
            throw e
        }
    }

    private fun chunksFor(length: Long, chunkSize: Int) = (length + chunkSize - 1) / chunkSize

    private fun aad(header: ByteArray, index: Int) =
        ByteBuffer.allocate(header.size + 4).put(header).putInt(index).array()
}
