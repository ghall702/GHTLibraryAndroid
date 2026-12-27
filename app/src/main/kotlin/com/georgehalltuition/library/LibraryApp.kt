package com.georgehalltuition.library

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.georgehalltuition.library.core.LibraryException
import com.georgehalltuition.library.data.SessionManager
import com.georgehalltuition.library.data.SessionState
import com.georgehalltuition.library.security.KeystoreSealer
import com.georgehalltuition.library.security.SecureStore
import com.georgehalltuition.library.ui.LookStore
import com.georgehalltuition.library.update.UpdateWorker
import com.georgehalltuition.library.update.Updater
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class LibraryApp : Application(), SingletonImageLoader.Factory {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    /** A book asked for by a link, until someone is signed in and ready to read it. */
    val linkedBook = MutableStateFlow<String?>(null)

    lateinit var session: SessionManager
        private set
    lateinit var looks: LookStore
        private set
    lateinit var updater: Updater
        private set

    override fun onCreate() {
        super.onCreate()
        looks = LookStore(this)
        updater = Updater(this, scope)
        val sealer = KeystoreSealer()
        session = SessionManager(
            this, scope, SecureStore(this, sealer), sealer,
            clearCovers = {
                SingletonImageLoader.get(this).let { it.memoryCache?.clear(); it.diskCache?.clear() }
            },
            onUnsentEvents = { SyncWorker.whenConnected(this) },
        )
        session.start()
        SyncWorker.schedule(this)
        UpdateWorker.schedule(this)
        watchNetwork()
        watchForeground()
    }

    private fun watchNetwork() {
        val manager = getSystemService(ConnectivityManager::class.java)
        _online.value = manager.activeNetwork != null
        manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val wasOffline = !_online.value
                _online.value = true
                if (wasOffline) session.library?.refresh(force = true)
            }

            override fun onLost(network: Network) {
                _online.value = false
            }
        })
    }

    /** Refreshes on return to the app, then checks the inbox every few minutes while it is open. */
    private fun watchForeground() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            private var polling: Job? = null

            override fun onStart(owner: LifecycleOwner) {
                updater.opened()
                polling = scope.launch {
                    session.state.collectLatest { state ->
                        val library = (state as? SessionState.SignedIn)?.library ?: return@collectLatest
                        library.refresh()
                        while (true) {
                            delay(INBOX_EVERY)
                            try {
                                library.refreshInbox()
                                library.vault.renewAll()
                            } catch (_: IOException) {
                            } catch (_: LibraryException) {
                            }
                        }
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                polling?.cancel()
            }
        })
    }

    /** Public thumbnails only. Private covers and books never go through this loader. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { OkHttpClient() })) }
            .build()

    private companion object {
        const val INBOX_EVERY = 180_000L
    }
}

val Context.libraryApp get() = applicationContext as LibraryApp

/** Deletes expired books even without a connection; with one, renews licences and sends events. */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val library = applicationContext.libraryApp.session.awaitLibrary() ?: return Result.success()
        return if (library.maintain() || isPeriodic) Result.success() else Result.retry()
    }

    private val isPeriodic get() = PERIODIC in tags

    companion object {
        private const val PERIODIC = "periodic"

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "upkeep", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS).addTag(PERIODIC).build(),
            )
        }

        fun whenConnected(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "send", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build(),
            )
        }
    }
}
