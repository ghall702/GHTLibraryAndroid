package com.georgehalltuition.library.data

import android.content.Context
import android.net.Uri
import com.georgehalltuition.library.BuildConfig
import com.georgehalltuition.library.core.ApiException
import com.georgehalltuition.library.core.AppNotApprovedException
import com.georgehalltuition.library.core.BookDownloader
import com.georgehalltuition.library.core.HttpClients
import com.georgehalltuition.library.core.LibraryApi
import com.georgehalltuition.library.core.LibraryException
import com.georgehalltuition.library.core.LibraryJson
import com.georgehalltuition.library.core.Me
import com.georgehalltuition.library.core.OAuthClient
import com.georgehalltuition.library.core.Pkce
import com.georgehalltuition.library.core.SessionEndedException
import com.georgehalltuition.library.core.TokenManager
import com.georgehalltuition.library.core.userMessage
import com.georgehalltuition.library.security.Sealer
import com.georgehalltuition.library.security.SecureStore
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

sealed interface SessionState {
    data object Loading : SessionState
    data class SignedOut(val notice: String? = null, val busy: Boolean = false) : SessionState
    /** This build isn't approved to connect. */
    data class Blocked(val message: String) : SessionState
    data class SignedIn(val library: UserLibrary) : SessionState
}

/** Who is signed in, and what must be destroyed when that changes. */
class SessionManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val store: SecureStore,
    private val sealer: Sealer,
    private val clearCovers: () -> Unit,
    private val onUnsentEvents: () -> Unit,
) {
    private val http: OkHttpClient = HttpClients.api()
    private val oauth = OAuthClient(http, BuildConfig.API_BASE, BuildConfig.OAUTH_CLIENT_ID)
    private val tokens = TokenManager(store, oauth)
    private val api = LibraryApi(http, BuildConfig.API_BASE, tokens)
    private val downloader = BookDownloader(HttpClients.bookDownload())
    private val vaultDir = File(context.filesDir, OfflineVault.DIRECTORY)

    private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
    val state: StateFlow<SessionState> = _state.asStateFlow()
    val library: UserLibrary? get() = (_state.value as? SessionState.SignedIn)?.library

    /** Entering and leaving a session never overlap. */
    private val transition = Mutex()

    init {
        api.onFatal = { error -> scope.launch { onFatal(error) } }
    }

    fun start(): Job = scope.launch {
        transition.withLock {
            if (!tokens.hasSession()) {
                // No owner means a sign-out: finish it, in case it was interrupted.
                if (store.getText(SecureStore.OWNER) == null) deletePersonalData()
                _state.value = SessionState.SignedOut()
                return@withLock
            }
            // Offline first: open with the last known person, then check with the library.
            val saved = store.getText(SecureStore.PERSON)
                ?.let { runCatching { LibraryJson.decodeFromString(Me.serializer(), it) }.getOrNull() }
            try {
                enter(saved ?: api.me())
            } catch (e: LibraryException) {
                _state.value = SessionState.SignedOut(e.userMessage())
            } catch (e: IOException) {
                _state.value = SessionState.SignedOut(e.userMessage())
            }
        }
    }

    suspend fun awaitLibrary(): UserLibrary? =
        (state.first { it !is SessionState.Loading } as? SessionState.SignedIn)?.library

    private suspend fun enter(person: Me) {
        val owner = store.getText(SecureStore.OWNER)
        if (owner != person.id) {
            // Someone else's (or nobody's) data: remove it before this person sees anything.
            deletePersonalData()
            store.putText(SecureStore.OWNER, person.id)
        }
        savePerson(person)
        val library = UserLibrary(
            person, LibraryDatabase.open(context, person.id, store), api, downloader, sealer, vaultDir,
            savePerson = ::savePerson, onUnsentEvents = onUnsentEvents,
        )
        library.vault.tidy()
        _state.value = SessionState.SignedIn(library)
        library.refresh(force = true)
    }

    private suspend fun savePerson(person: Me) =
        store.putText(SecureStore.PERSON, LibraryJson.encodeToString(Me.serializer(), person))

    // Sign in

    val isClientConfigured get() = !BuildConfig.OAUTH_CLIENT_ID.startsWith("REPLACE_")

    /** Prepares one sign-in attempt and hands its address to [open], which shows a browser tab. */
    fun beginSignIn(open: (Uri) -> Unit): Job = scope.launch {
        if (_state.value !is SessionState.SignedOut) return@launch
        _state.value = SessionState.SignedOut(busy = true)
        val notice = try {
            val endpoints = oauth.discover()
            val attempt = Pkce.newAttempt()
            // Saved (encrypted) because Android may stop the app while the browser is open.
            store.putText(SecureStore.SIGN_IN, "${attempt.state}\n${attempt.verifier}")
            open(Uri.parse(oauth.authorizationUrl(endpoints, attempt)))
            null
        } catch (e: IOException) {
            e.userMessage()
        } catch (e: AppNotApprovedException) {
            _state.value = SessionState.Blocked(e.userMessage())
            return@launch
        } catch (e: LibraryException) {
            e.userMessage()
        }
        _state.value = SessionState.SignedOut(notice)
    }

    fun noBrowser() {
        _state.value = SessionState.SignedOut("You need a web browser on this device to sign in.")
    }

    fun finishSignIn(callback: Uri): Job = scope.launch {
        transition.withLock {
            if (_state.value is SessionState.SignedIn) return@withLock
            val saved = store.getText(SecureStore.SIGN_IN)?.split('\n')
            val state = callback.getQueryParameter("state").orEmpty()
            if (saved?.size != 2 || !Pkce.constantTimeEquals(saved[0], state)) {
                _state.value = SessionState.SignedOut("That sign-in didn’t match this app’s request. Please try again.")
                return@withLock
            }
            store.put(SecureStore.SIGN_IN, null) // One use only.
            when (callback.getQueryParameter("error")) {
                null -> Unit
                "access_denied" -> {
                    _state.value = SessionState.SignedOut("Sign-in was cancelled.")
                    return@withLock
                }
                "invalid_client", "unauthorized_client" -> {
                    _state.value = SessionState.Blocked(AppNotApprovedException().userMessage())
                    return@withLock
                }
                else -> {
                    val text = callback.getQueryParameter("error_description")?.take(300)
                    _state.value = SessionState.SignedOut(text ?: "Sign-in was refused. Please try again.")
                    return@withLock
                }
            }
            val code = callback.getQueryParameter("code")
            if (code.isNullOrEmpty()) {
                _state.value = SessionState.SignedOut("Sign-in didn’t finish. Please try again.")
                return@withLock
            }
            _state.value = SessionState.SignedOut(busy = true)
            try {
                tokens.set(oauth.exchange(code, saved[1]))
                enter(api.me())
            } catch (e: AppNotApprovedException) {
                tokens.set(null)
                _state.value = SessionState.Blocked(e.userMessage())
            } catch (e: LibraryException) {
                tokens.set(null)
                _state.value = SessionState.SignedOut(e.userMessage())
            } catch (e: IOException) {
                tokens.set(null)
                _state.value = SessionState.SignedOut(e.userMessage())
            }
        }
    }

    fun dismissBlocked() {
        if (_state.value is SessionState.Blocked) _state.value = SessionState.SignedOut()
    }

    // Sign out

    /** Signs out and deletes everything this person had on the device. */
    fun signOut(): Job = scope.launch {
        // Give reading that hasn't been sent yet a last chance to go.
        library?.let { withTimeoutOrNull(4_000) { it.tracker.flush() } }
        transition.withLock { leave(SessionState.SignedOut(), deleteData = true) }
    }

    private suspend fun onFatal(error: LibraryException): Unit = transition.withLock {
        when {
            error is ApiException && error.isAccountDisabled ->
                leave(SessionState.SignedOut(error.userMessage()), deleteData = true)
            error is ApiException && error.isAppReadingNotAllowed -> {
                library?.readingNotAllowed()
                Unit
            }
            // Saved books stay encrypted for this person's next sign-in; anyone else's sign-in deletes them.
            error is AppNotApprovedException ->
                leave(SessionState.Blocked(error.userMessage()), deleteData = false)
            error is SessionEndedException && library != null ->
                leave(SessionState.SignedOut(error.userMessage()), deleteData = false)
            else -> Unit
        }
    }

    private suspend fun leave(next: SessionState, deleteData: Boolean) {
        val leaving = library
        // Change what's on screen first, so nothing is still using the database when it closes.
        _state.value = next
        tokens.set(null)
        leaving?.close()
        if (deleteData) deletePersonalData()
    }

    private suspend fun deletePersonalData() {
        // Tokens for a person signing in survive. Keys go first: without them the rest is unreadable.
        val keep = store.load()
        store.clear()
        store.save(keep)
        OfflineVault.wipe(vaultDir)
        LibraryDatabase.deleteAll(context)
        clearCovers()
    }
}
