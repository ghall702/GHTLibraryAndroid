package com.georgehalltuition.library.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A published version of this app. */
data class AppRelease(val version: String, val url: String, val size: Long, val sha256: String?)

/** Reads GitHub's description of the newest release. */
object AppReleases {
    const val LATEST = "https://api.github.com/repos/ghall702/GHTLibraryAndroid/releases/latest"
    private const val FILES = "https://github.com/ghall702/GHTLibraryAndroid/releases/download/"
    private const val FILE = "GeorgeHallLibrary.apk"

    @Serializable
    private data class Release(
        @SerialName("tag_name") val tag: String = "",
        val draft: Boolean = false,
        val prerelease: Boolean = false,
        val assets: List<Asset> = emptyList(),
    )

    @Serializable
    private data class Asset(
        val name: String = "",
        @SerialName("browser_download_url") val url: String = "",
        val size: Long = 0,
        val digest: String? = null,
    )

    /** Null if there is nothing there this app should install. */
    fun parse(json: String): AppRelease? {
        val release = runCatching { LibraryJson.decodeFromString(Release.serializer(), json) }.getOrNull() ?: return null
        val version = release.tag.removePrefix("v")
        if (release.draft || release.prerelease || numbers(version) == null) return null
        val file = release.assets.firstOrNull { it.name == FILE && it.url.startsWith(FILES) } ?: return null
        return AppRelease(version, file.url, file.size, file.digest?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")?.lowercase())
    }

    fun isNewer(version: String, than: String): Boolean {
        val a = numbers(version) ?: return false
        val b = numbers(than) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val difference = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (difference != 0) return difference > 0
        }
        return false
    }

    private fun numbers(version: String): List<Int>? =
        version.split('.').map { it.toIntOrNull()?.takeIf { n -> n >= 0 } ?: return null }
}
