package com.watchnav.com

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class Release(val version: String, val url: String, val sha256: String)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Current : UpdateState
    data object CheckFailed : UpdateState
    data class Available(val release: Release, val downloadFailed: Boolean = false) : UpdateState
    data class Downloading(val release: Release, val percent: Int) : UpdateState
    data class Ready(val release: Release) : UpdateState
}

/**
 * Offers newer releases from GitHub. The download is checked against the SHA-256
 * published with it; Android then asks the user to confirm, and refuses an APK signed with another key.
 */
object AppUpdater {

    private const val TAG = "AppUpdater"
    private const val REPO = "mahme05/WatchNav"
    private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
    private const val MAX_APK_BYTES = 100L * 1024 * 1024

    /** Debug builds are signed with a different key, so a release can't install over them. */
    val isSupported = !BuildConfig.DEBUG

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = _state.asStateFlow()

    // Outlives the screen, so rotating the phone doesn't abort a download.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lastCheckMs: Long? = null

    /** Automatic checks run at most every few hours and stay quiet when they fail. */
    fun check(context: Context, manual: Boolean = false) {
        if (!isSupported) return
        val previous = _state.value
        if (previous is UpdateState.Checking || previous is UpdateState.Downloading || previous is UpdateState.Ready) return
        val now = SystemClock.elapsedRealtime()
        if (!manual && lastCheckMs?.let { now - it < CHECK_INTERVAL_MS } == true) return
        lastCheckMs = now

        val apk = apkFile(context)
        if (previous !is UpdateState.Available) _state.value = UpdateState.Checking
        scope.launch {
            _state.value = try {
                val release = fetchNewer(BuildConfig.VERSION_NAME)
                if (release == null) apk.delete() // left over from the update that got us here
                release?.let { UpdateState.Available(it) } ?: UpdateState.Current
            } catch (e: Exception) {
                Log.w(TAG, "Update check failed: $e")
                when {
                    previous is UpdateState.Available -> previous
                    manual -> UpdateState.CheckFailed
                    else -> UpdateState.Idle
                }
            }
        }
    }

    /** Downloads the available release; the state becomes Ready once it is verified. */
    fun download(context: Context): Job? {
        val release = (_state.value as? UpdateState.Available)?.release ?: return null
        val apk = apkFile(context)
        _state.value = UpdateState.Downloading(release, 0)
        return scope.launch {
            _state.value = try {
                downloadVerified(release, apk) { _state.value = UpdateState.Downloading(release, it) }
                UpdateState.Ready(release)
            } catch (e: Exception) {
                Log.w(TAG, "Update download failed: $e")
                apk.delete()
                UpdateState.Available(release, downloadFailed = true)
            }
        }
    }

    /** Opens Android's installer, which asks for the install permission itself if needed. */
    fun install(context: Context) {
        val release = (_state.value as? UpdateState.Ready)?.release ?: return
        val apk = apkFile(context)
        try {
            if (!apk.isFile) throw IOException("APK was cleared from the cache")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Could not open the installer: $e")
            _state.value = UpdateState.Available(release, downloadFailed = true)
        }
    }

    private fun apkFile(context: Context) = File(context.cacheDir, "updates/WatchNav.apk")

    // A plain release file, not api.github.com: the API allows only 60 anonymous requests
    // an hour per IP address, which phones on mobile data often share.
    internal fun fetchNewer(installed: String): Release? {
        val connection = open("https://github.com/$REPO/releases/latest/download/update.json")
        return try {
            parseNewer(connection.inputStream.bufferedReader().use { it.readText() }, installed)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Reads the update.json written by the release workflow.
     * @return the release if it is newer than [installed]; throws if the file is malformed.
     */
    internal fun parseNewer(json: String, installed: String): Release? {
        val root = JSONObject(json)
        val version = root.getString("version")
        val sha256 = root.getString("sha256")
        require(Regex("""\d{1,6}(\.\d{1,6}){1,3}""").matches(version)) { "Unexpected version: $version" }
        require(Regex("[0-9a-f]{64}").matches(sha256)) { "Unexpected checksum: $sha256" }
        if (!isNewer(version, installed)) return null
        return Release(version, "https://github.com/$REPO/releases/download/v$version/WatchNav-$version.apk", sha256)
    }

    private fun isNewer(candidate: String, installed: String): Boolean {
        val a = candidate.split('.').map(String::toInt)
        val b = installed.split('.').map(String::toInt)
        for (i in 0 until maxOf(a.size, b.size)) {
            val difference = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (difference != 0) return difference > 0
        }
        return false
    }

    internal fun downloadVerified(release: Release, target: File, onProgress: (Int) -> Unit = {}) {
        target.parentFile?.mkdirs()
        val sha256 = MessageDigest.getInstance("SHA-256")
        val connection = open(release.url)
        try {
            val length = connection.getHeaderField("Content-Length")?.toLongOrNull() ?: 0
            var total = 0L
            var percent = 0
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_APK_BYTES) throw IOException("Download is too large")
                        output.write(buffer, 0, count)
                        sha256.update(buffer, 0, count)
                        val now = if (length > 0) (total * 100 / length).toInt().coerceAtMost(100) else 0
                        if (now != percent) {
                            percent = now
                            onProgress(now)
                        }
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        val actual = sha256.digest().joinToString("") { "%02x".format(it) }
        if (actual != release.sha256) throw IOException("Checksum mismatch")
    }

    private fun open(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", "WatchNav-Android")
        if (connection.responseCode != HttpURLConnection.HTTP_OK) {
            val code = connection.responseCode
            connection.disconnect()
            throw IOException("HTTP $code")
        }
        return connection
    }
}
