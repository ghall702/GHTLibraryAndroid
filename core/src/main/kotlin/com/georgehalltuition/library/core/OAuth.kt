package com.georgehalltuition.library.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** OAuth 2.1 authorization code + PKCE for a public client. There is no client secret. */
class OAuthClient(
    private val http: OkHttpClient,
    private val apiBase: String,
    val clientId: String,
    private val requireHttps: Boolean = true,
    private val now: () -> Long = System::currentTimeMillis,
) {
    @Volatile private var endpoints: OAuthEndpoints? = null

    /** Reads where to sign in from the API root. Never touches `registration_endpoint`. */
    suspend fun discover(): OAuthEndpoints {
        endpoints?.let { return it }
        val response = http.newCall(Request.Builder().url(apiBase).build()).await()
        val text = response.use {
            val body = withContext(Dispatchers.IO) { it.body.string() }
            if (!it.isSuccessful) throw errorFrom(it.code, body)
            body
        }
        val found = runCatching { LibraryJson.decodeFromString<Discovery>(text).oauth }
            .getOrElse { throw InvalidResponseException() }
        for (url in listOf(found.authorizationEndpoint, found.tokenEndpoint)) {
            val parsed = url.toHttpUrlOrNull() ?: throw InvalidResponseException()
            if (requireHttps && !parsed.isHttps) throw InvalidResponseException()
        }
        endpoints = found
        return found
    }

    fun authorizationUrl(endpoints: OAuthEndpoints, attempt: PkceAttempt): String =
        endpoints.authorizationEndpoint.toHttpUrl().newBuilder()
            .addQueryParameter("response_type", "code")
            .addQueryParameter("client_id", clientId)
            .addQueryParameter("redirect_uri", REDIRECT_URI)
            .addQueryParameter("scope", SCOPE)
            .addQueryParameter("state", attempt.state)
            .addQueryParameter("code_challenge", attempt.challenge)
            .addQueryParameter("code_challenge_method", "S256")
            .build().toString()

    suspend fun exchange(code: String, verifier: String): TokenSet = token(
        "grant_type" to "authorization_code",
        "code" to code,
        "redirect_uri" to REDIRECT_URI,
        "client_id" to clientId,
        "code_verifier" to verifier,
    )

    suspend fun refresh(refreshToken: String): TokenSet = token(
        "grant_type" to "refresh_token",
        "refresh_token" to refreshToken,
        "client_id" to clientId,
        previousRefresh = refreshToken,
    )

    private suspend fun token(vararg fields: Pair<String, String>, previousRefresh: String? = null): TokenSet {
        val form = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
        val request = Request.Builder().url(discover().tokenEndpoint).post(form)
            .header("Accept", "application/json").build()
        val text = http.newCall(request).await().use {
            val body = withContext(Dispatchers.IO) { it.body.string() }
            if (!it.isSuccessful) throw errorFrom(it.code, body)
            body
        }
        val r = runCatching { LibraryJson.decodeFromString<TokenResponse>(text) }
            .getOrElse { throw InvalidResponseException() }
        return TokenSet(
            accessToken = r.accessToken,
            refreshToken = r.refreshToken ?: previousRefresh,
            expiresAtMillis = now() + (r.expiresIn ?: 3600L) * 1000,
        )
    }

    @Serializable
    private class TokenResponse(
        @SerialName("access_token") val accessToken: String,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("expires_in") val expiresIn: Long? = null,
    )

    companion object {
        const val REDIRECT_URI = "ghlibrary://oauth/callback"
        const val SCOPE = "openid email profile"
    }
}

/** Reads both the API's `{error, message}` and OAuth's `{error, error_description}`. */
internal fun errorFrom(status: Int, body: String): LibraryException {
    val e = runCatching { LibraryJson.decodeFromString<ErrorBody>(body) }.getOrNull()
    val text = e?.message ?: e?.description
    if (e?.error == "invalid_client") return AppNotApprovedException(text)
    return ApiException(status, e?.error ?: "http_$status", text.orEmpty())
}

@Serializable
private class ErrorBody(
    val error: String? = null,
    val message: String? = null,
    @SerialName("error_description") val description: String? = null,
)

/** Where tokens live. On Android this is encrypted with a Keystore key. */
interface TokenStore {
    suspend fun load(): TokenSet?
    suspend fun save(tokens: TokenSet?)
}

/** Hands out a valid access token. Refreshes are serialised: refresh tokens may be single-use. */
class TokenManager(
    private val store: TokenStore,
    private val oauth: OAuthClient,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private var tokens: TokenSet? = null
    private var loaded = false

    private suspend fun current(): TokenSet? {
        if (!loaded) {
            tokens = store.load()
            loaded = true
        }
        return tokens
    }

    suspend fun hasSession(): Boolean = mutex.withLock { current() != null }

    suspend fun set(value: TokenSet?) = mutex.withLock {
        store.save(value)
        tokens = value
        loaded = true
    }

    /** A token good for at least another minute. */
    suspend fun accessToken(): String = mutex.withLock {
        val t = current() ?: throw SessionEndedException()
        if (t.expiresAtMillis - now() > 60_000) t.accessToken else refresh(t).accessToken
    }

    /** After a 401 for [failed]: refresh once, unless another request already has. */
    suspend fun accessTokenAfter401(failed: String): String = mutex.withLock {
        val t = current() ?: throw SessionEndedException()
        if (t.accessToken != failed) t.accessToken else refresh(t).accessToken
    }

    // Not cancellable: once the server has rotated the refresh token, the new one must be saved.
    private suspend fun refresh(old: TokenSet): TokenSet = withContext(NonCancellable) {
        val refreshToken = old.refreshToken
        val fresh = try {
            if (refreshToken == null) throw SessionEndedException()
            oauth.refresh(refreshToken)
        } catch (e: ApiException) {
            // Only a definite refusal ends the session; an unwell server does not.
            if (e.status >= 500 || e.status == 429 || e.status == 408) throw e
            forget()
            throw SessionEndedException()
        } catch (e: SessionEndedException) {
            forget()
            throw e
        }
        store.save(fresh)
        tokens = fresh
        fresh
    }

    private suspend fun forget() {
        store.save(null)
        tokens = null
    }
}
