package com.georgehalltuition.library

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.georgehalltuition.library.core.BookLink
import com.georgehalltuition.library.data.SessionState
import com.georgehalltuition.library.reader.ReaderActivity
import com.georgehalltuition.library.ui.BlockedScreen
import com.georgehalltuition.library.ui.LibraryNavigation
import com.georgehalltuition.library.ui.LibraryTheme
import com.georgehalltuition.library.ui.PickLookScreen
import com.georgehalltuition.library.ui.SignInScreen

class MainActivity : ComponentActivity() {
    private val session get() = libraryApp.session

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleLink(intent)
        setContent {
            val choice by libraryApp.looks.choice.collectAsStateWithLifecycle()
            LibraryTheme(choice.shown) {
                Surface(Modifier.fillMaxSize()) {
                    val state by session.state.collectAsStateWithLifecycle()
                    val online by libraryApp.online.collectAsStateWithLifecycle()
                    when (val s = state) {
                        SessionState.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                        is SessionState.SignedOut -> SignInScreen(s.notice, s.busy, ::signIn)
                        is SessionState.Blocked -> BlockedScreen(s.message, session::dismissBlocked)
                        is SessionState.SignedIn -> key(s.library) {
                            val me by s.library.me.collectAsStateWithLifecycle()
                            if (choice.isBy(me.id)) {
                                val linked by libraryApp.linkedBook.collectAsStateWithLifecycle()
                                LaunchedEffect(linked) {
                                    linked?.let {
                                        // Drawing home and the book in one go is too much at once for a slow phone.
                                        repeat(3) { withFrameNanos {} }
                                        libraryApp.linkedBook.value = null
                                        ReaderActivity.open(this@MainActivity, it)
                                    }
                                }
                                LibraryNavigation(s.library, online, libraryApp.updater, { libraryApp.looks.pick(it, me.id) }) { session.signOut() }
                            } else {
                                PickLookScreen(choice.shown, null) { libraryApp.looks.pick(it, me.id) }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    private fun signIn() {
        session.beginSignIn { uri ->
            runOnUiThread {
                try {
                    CustomTabsIntent.Builder().setShareState(CustomTabsIntent.SHARE_STATE_OFF).build()
                        .launchUrl(this, uri)
                } catch (_: android.content.ActivityNotFoundException) {
                    session.noBrowser()
                }
            }
        }
    }

    private fun handleLink(intent: Intent?) {
        val uri = intent?.data ?: return
        // Reopening from the recents screen replays the last intent; that isn't a new request.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        if (uri.scheme == "ghlibrary" && uri.host == "oauth" && uri.path == "/callback") {
            session.finishSignIn(uri)
        } else {
            BookLink.parse(uri.toString())?.let { libraryApp.linkedBook.value = it }
        }
        intent.data = null
    }
}
