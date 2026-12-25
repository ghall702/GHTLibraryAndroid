package com.georgehalltuition.library.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppReleasesTest {
    private fun json(
        tag: String = "v1.0.12", name: String = "GeorgeHallLibrary.apk", extra: String = "",
        url: String = "https://github.com/ghall702/GHTLibraryAndroid/releases/download/v1.0.12/GeorgeHallLibrary.apk",
    ) = """{"tag_name":"$tag","body":"x"$extra,"assets":[{"name":"notes.txt","browser_download_url":"x"},
        {"name":"$name","browser_download_url":"$url","size":42,"digest":"sha256:ABCD"}]}"""

    @Test fun `reads the newest release`() {
        val release = AppReleases.parse(json())!!
        assertEquals("1.0.12", release.version)
        assertEquals(42L, release.size)
        assertEquals("abcd", release.sha256)
    }

    @Test fun `ignores anything that isn't this app's own published file`() {
        assertNull(AppReleases.parse(json(url = "https://example.com/GeorgeHallLibrary.apk")))
        assertNull(AppReleases.parse(json(url = "http://github.com/ghall702/GHTLibraryAndroid/releases/download/a.apk")))
        assertNull(AppReleases.parse(json(name = "Other.apk")))
        assertNull(AppReleases.parse(json(tag = "nightly")))
        assertNull(AppReleases.parse(json(extra = ""","prerelease":true""")))
        assertNull(AppReleases.parse(json(extra = ""","draft":true""")))
        assertNull(AppReleases.parse("""{"message":"Not Found"}"""))
        assertNull(AppReleases.parse("<html>"))
    }

    @Test fun `compares versions as numbers`() {
        assertTrue(AppReleases.isNewer("1.0.10", "1.0.9"))
        assertTrue(AppReleases.isNewer("1.1", "1.0.99"))
        assertFalse(AppReleases.isNewer("1.0.9", "1.0.9"))
        assertFalse(AppReleases.isNewer("1.0", "1.0.0"))
        assertFalse(AppReleases.isNewer("1.0.8", "1.0.9"))
        assertFalse(AppReleases.isNewer("nonsense", "1.0.9"))
    }
}
