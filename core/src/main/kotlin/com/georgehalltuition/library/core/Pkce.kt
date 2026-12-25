package com.georgehalltuition.library.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** One sign-in attempt: PKCE verifier/challenge (S256) and the anti-forgery `state`. */
data class PkceAttempt(val verifier: String, val state: String) {
    val challenge: String get() = Pkce.challenge(verifier)

    /** Keeps the secret values out of any accidental string interpolation. */
    override fun toString() = "PkceAttempt(…)"
}

object Pkce {
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    fun newAttempt(random: SecureRandom = SecureRandom()) =
        PkceAttempt(verifier = token(random, 64), state = token(random, 32))

    fun challenge(verifier: String): String =
        encoder.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
        )

    fun constantTimeEquals(a: String, b: String): Boolean =
        MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    private fun token(random: SecureRandom, bytes: Int) =
        encoder.encodeToString(ByteArray(bytes).also(random::nextBytes))
}
