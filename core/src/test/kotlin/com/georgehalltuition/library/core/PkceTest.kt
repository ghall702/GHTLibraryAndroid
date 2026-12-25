package com.georgehalltuition.library.core

import org.junit.Assert.*
import org.junit.Test

class PkceTest {
    @Test fun `matches the RFC 7636 example`() = assertEquals(
        "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
        Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
    )

    @Test fun `attempts are random, url-safe and long enough`() {
        val attempts = List(50) { Pkce.newAttempt() }
        assertEquals(50, attempts.map { it.verifier }.toSet().size)
        assertEquals(50, attempts.map { it.state }.toSet().size)
        attempts.forEach {
            assertTrue(it.verifier.matches(Regex("[A-Za-z0-9_-]{43,128}")))
            assertTrue(it.state.matches(Regex("[A-Za-z0-9_-]{43}")))
            assertFalse(it.toString().contains(it.verifier))
        }
    }
}
