package com.georgehalltuition.library.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.content.IntentCompat
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.georgehalltuition.library.BuildConfig
import com.georgehalltuition.library.core.AppRelease
import com.georgehalltuition.library.core.AppReleases
import com.georgehalltuition.library.libraryApp
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request

sealed class UpdateState(val message: String) {
    data object Idle : UpdateState("")
    data object Checking : UpdateState("Checking…")
    data object UpToDate : UpdateState("You’re up to date.")
    data class Available(val version: String) : UpdateState("Version $version is waiting to download.")
    data class Downloading(val version: String, val progress: Float) : UpdateState("Downloading version $version…")
    data class Ready(val version: String) : UpdateState("Version $version is ready to install.")
    data class Failed(val reason: String) : UpdateState(reason)
}

/**
 * Keeps the app up to date from its own GitHub releases. Nothing about the reader is sent.
 *
 * A download is only installed if it is this app, newer, and signed with the same key as the copy
 * already installed. Android checks the signature again itself.
 */
class Updater(private val context: Context, private val scope: CoroutineScope) {
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val folder = File(context.cacheDir, "updates")
    private val lock = Mutex()
    private val client by lazy {
        OkHttpClient.Builder().cache(null).cookieJar(CookieJar.NO_COOKIES).followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    }

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val _automatic = MutableStateFlow(prefs.getBoolean(AUTOMATIC, true))
    val automatic: StateFlow<Boolean> = _automatic.asStateFlow()

    fun setAutomatic(on: Boolean) {
        prefs.edit { putBoolean(AUTOMATIC, on) }
        _automatic.value = on
        if (on) opened()
    }

    /** Called when the app comes to the front. Looks at most every few hours. */
    fun opened() {
        val since = System.currentTimeMillis() - prefs.getLong(CHECKED, 0)
        if (!automatic.value || (since in 0 until CHECK_EVERY && state.value !is UpdateState.Idle)) return
        scope.launch { check(mayDownload = onWifi()) }
    }

    /** The button in Settings: whatever the next step is. */
    fun next() {
        scope.launch { if (state.value is UpdateState.Ready) install() else check(mayDownload = true) }
    }

    /** For the daily check while the app is closed. */
    suspend fun inBackground() {
        if (!automatic.value) return
        check(mayDownload = onWifi())
        // From Android 12 an app may update itself quietly once it has done so before.
        // Never while someone is reading, because installing closes the app.
        if (state.value is UpdateState.Ready && !inFront() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            context.packageManager.canRequestPackageInstalls()
        ) install()
    }

    private suspend fun check(mayDownload: Boolean) = lock.withLock {
        withContext(Dispatchers.IO) {
            val before = _state.value
            try {
                if (before !is UpdateState.Ready) _state.value = UpdateState.Checking
                val request = Request.Builder().url(AppReleases.LATEST).header("Accept", "application/vnd.github+json").build()
                val release = client.newCall(request).execute().use {
                    if (it.code == 404) null
                    else if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                    else AppReleases.parse(it.body.string())
                }
                prefs.edit { putLong(CHECKED, System.currentTimeMillis()) }
                if (release == null || !AppReleases.isNewer(release.version, BuildConfig.VERSION_NAME)) {
                    folder.deleteRecursively()
                    _state.value = UpdateState.UpToDate
                    return@withContext
                }
                val file = fileFor(release.version)
                when {
                    file.exists() && isOurs(file) -> _state.value = UpdateState.Ready(release.version)
                    mayDownload -> {
                        download(release, file)
                        _state.value = UpdateState.Ready(release.version)
                    }
                    else -> _state.value = UpdateState.Available(release.version)
                }
            } catch (_: IOException) {
                _state.value = before as? UpdateState.Ready ?: UpdateState.Failed("Couldn’t check for updates. Try again later.")
            }
        }
    }

    private fun fileFor(version: String) = File(folder, "$version.apk")

    private fun download(release: AppRelease, file: File) {
        folder.deleteRecursively()
        folder.mkdirs()
        val part = File(folder, "part")
        val digest = MessageDigest.getInstance("SHA-256")
        client.newCall(Request.Builder().url(release.url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            part.outputStream().use { out ->
                val input = response.body.byteStream()
                val buffer = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    digest.update(buffer, 0, n)
                    done += n
                    if (done > MAX_SIZE) throw IOException("Too large")
                    _state.value = UpdateState.Downloading(release.version, done.toFloat() / release.size.coerceAtLeast(1))
                }
            }
        }
        val sum = digest.digest().joinToString("") { "%02x".format(it) }
        if ((release.sha256 != null && release.sha256 != sum) || !isOurs(part) || !part.renameTo(file)) {
            folder.deleteRecursively()
            throw IOException("Not a valid update")
        }
    }

    /** This app, newer than this copy, and signed with the same key. */
    private fun isOurs(file: File): Boolean {
        val manager = context.packageManager
        val mine = manager.getPackageInfo(context.packageName, SIGNERS)
        val theirs = manager.getPackageArchiveInfo(file.path, SIGNERS) ?: return false
        return theirs.packageName == mine.packageName &&
            PackageInfoCompat.getLongVersionCode(theirs) > PackageInfoCompat.getLongVersionCode(mine) &&
            signers(theirs).let { it.isNotEmpty() && it == signers(mine) }
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> =
        (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures)
            .orEmpty().map { it.toCharsString() }.toSet()

    /** Hands the file to Android's installer, which asks first unless it doesn't need to. */
    private suspend fun install() = lock.withLock {
        withContext(Dispatchers.IO) {
            val ready = _state.value as? UpdateState.Ready ?: return@withContext
            val file = fileFor(ready.version)
            if (!file.exists() || !isOurs(file)) {
                folder.deleteRecursively()
                _state.value = UpdateState.Available(ready.version)
                return@withContext
            }
            val installer = context.packageManager.packageInstaller
            try {
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(context.packageName)
                    setSize(file.length())
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    }
                }
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    session.openWrite("app", 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                    val mutable = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    session.commit(
                        PendingIntent.getBroadcast(
                            context, id, Intent(context, UpdateReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or mutable,
                        ).intentSender,
                    )
                }
            } catch (_: IOException) {
                _state.value = UpdateState.Failed("The update couldn’t be installed. Check there’s enough free space.")
            } catch (_: SecurityException) {
                _state.value = UpdateState.Failed("This device doesn’t allow the app to install updates.")
            }
        }
    }

    internal fun installFailed(status: Int) {
        // Turning the request down isn't a failure; it stays ready for next time.
        if (status == PackageInstaller.STATUS_FAILURE_ABORTED) return
        folder.deleteRecursively()
        _state.value = UpdateState.Failed("The update couldn’t be installed. It will be tried again.")
    }

    internal fun inFront() = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun onWifi(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        return manager.getNetworkCapabilities(manager.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
    }

    private companion object {
        const val AUTOMATIC = "automatic"
        const val CHECKED = "checked"
        const val CHECK_EVERY = 6 * 3_600_000L
        const val MAX_SIZE = 300L * 1024 * 1024

        @Suppress("DEPRECATION")
        val SIGNERS = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    }
}

/** Hears back from Android's installer. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = context.libraryApp.updater
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // In the background, leave it: the app offers the update when it is next opened.
                val ask = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (ask != null && updater.inFront()) context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            else -> updater.installFailed(status)
        }
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        applicationContext.libraryApp.updater.inBackground()
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "updates", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UpdateWorker>(1, TimeUnit.DAYS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build(),
            )
        }
    }
}
