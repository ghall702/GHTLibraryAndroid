package com.georgehalltuition.library.core

import java.io.ByteArrayOutputStream
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class BookCipherTest {
    private val key = Random(1).nextBytes(32)
    private val header = 36
    private val chunk = 1000
    private val sealedChunk = 12 + chunk + 16

    private fun seal(plain: ByteArray, k: ByteArray = key, size: Int = chunk) =
        ByteArrayOutputStream().also { BookCipher.encrypt(plain, k, it, size) }.toByteArray()

    private fun rejects(file: ByteArray, k: ByteArray = key) =
        assertThrows(BookCipher.DamagedException::class.java) { BookCipher.decrypt(file.inputStream(), k) }

    @Test fun `round trips at chunk boundaries`() {
        for (n in listOf(1, 999, 1000, 1001, 3000, 3001)) {
            val plain = Random(n).nextBytes(n)
            assertArrayEquals(plain, BookCipher.decrypt(seal(plain).inputStream(), key))
        }
        val big = Random(9).nextBytes(BookCipher.CHUNK_SIZE * 2 + 5)
        assertArrayEquals(big, BookCipher.decrypt(seal(big, size = BookCipher.CHUNK_SIZE).inputStream(), key))
    }

    @Test fun `ciphertext hides the content and never repeats`() {
        val plain = "%PDF-1.7 George Hall ".repeat(200).toByteArray()
        val a = seal(plain); val b = seal(plain)
        assertFalse(String(a, Charsets.ISO_8859_1).contains("PDF"))
        assertFalse(a.contentEquals(b))
        val nonces = (0 until 4).map { a.copyOfRange(header + it * sealedChunk, header + it * sealedChunk + 12).toList() }
        assertEquals(4, nonces.toSet().size)
    }

    @Test fun `any flipped byte is rejected`() {
        val file = seal(Random(2).nextBytes(2500))
        for (i in file.indices step 7) {
            rejects(file.clone().also { it[i] = (it[i].toInt() xor 1).toByte() })
        }
    }

    @Test fun `wrong key is rejected`() { rejects(seal(ByteArray(10)), Random(3).nextBytes(32)) }

    @Test fun `reordered, truncated, extended and spliced files are rejected`() {
        val file = seal(Random(4).nextBytes(3000))
        fun part(f: ByteArray, i: Int) = f.copyOfRange(header + i * sealedChunk, header + (i + 1) * sealedChunk)
        val head = file.copyOfRange(0, header)
        rejects(head + part(file, 1) + part(file, 0) + part(file, 2))
        rejects(file.copyOf(file.size - sealedChunk))
        rejects(file.copyOf(file.size - 1))
        rejects(file + byteArrayOf(0))
        rejects(ByteArray(0))
        val other = seal(Random(5).nextBytes(3000))
        rejects(head + part(file, 0) + part(other, 1) + part(file, 2))
    }
}
