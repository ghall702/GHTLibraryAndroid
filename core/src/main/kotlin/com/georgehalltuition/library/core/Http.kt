package com.georgehalltuition.library.core

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

object HttpClients {
    /** JSON API calls. No cache, no cookies, no logging. */
    fun api(): OkHttpClient = OkHttpClient.Builder()
        .cache(null)
        .cookieJar(CookieJar.NO_COOKIES)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        // A bearer token must never follow a redirect to another host.
        .followRedirects(false)
        .build()

    /** Signed book and cover links only: straight into memory. No cache, cookies, or logging. */
    fun bookDownload(): OkHttpClient = OkHttpClient.Builder()
        .cache(null)
        .cookieJar(CookieJar.NO_COOKIES)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followSslRedirects(false)
        .build()
}

internal suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
        override fun onResponse(call: Call, response: Response) =
            cont.resume(response) { _, r, _ -> r.close() }
    })
}

/** Fetches a five-minute signed link into memory. No bearer token is sent to the file host. */
class BookDownloader(private val client: OkHttpClient, private val requireHttps: Boolean = true) {
    suspend fun fetch(url: String, onProgress: (Float) -> Unit = {}): ByteArray {
        val parsed = url.toHttpUrlOrNull()
        if (parsed == null || (requireHttps && !parsed.isHttps)) throw DownloadException()
        val call = client.newCall(Request.Builder().url(parsed).build())
        return call.await().use { response ->
            if (!response.isSuccessful) throw DownloadException()
            withContext(Dispatchers.IO) {
                val length = response.body.contentLength()
                if (length > Int.MAX_VALUE - 16) throw DownloadException()
                val bytes = response.body.byteStream().use { input ->
                    if (length <= 0) {
                        input.readBytes()
                    } else {
                        val out = ByteArray(length.toInt())
                        var read = 0
                        while (read < out.size) {
                            val n = input.read(out, read, minOf(64 * 1024, out.size - read))
                            if (n < 0) throw DownloadException()
                            read += n
                            onProgress(read.toFloat() / out.size)
                        }
                        out
                    }
                }
                if (bytes.isEmpty()) throw DownloadException()
                bytes
            }
        }
    }
}
