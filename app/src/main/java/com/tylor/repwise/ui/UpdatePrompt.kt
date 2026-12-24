package com.tylor.repwise.ui

import android.content.Context
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.tylor.repwise.InstallReceiver
import com.tylor.repwise.core.releaseVersionCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val RELEASE = "https://api.github.com/repos/tylorfaber-arch/RepWise/releases/tags/latest"
private const val APK = "https://github.com/tylorfaber-arch/RepWise/releases/download/latest/RepWise.apk"

/** True when the published build is newer. Offline or any other failure counts as no update. */
private suspend fun updateAvailable(context: Context): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val connection = URL(RELEASE).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("User-Agent", "RepWise")
        val notes = try {
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).getString("body")
        } finally {
            connection.disconnect()
        }
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        (releaseVersionCode(notes) ?: 0) > installed
    }.getOrDefault(false)
}

/** Streams the new APK into an Android install session; [InstallReceiver] takes it from there. */
private suspend fun install(context: Context, progress: (Float) -> Unit) = withContext(Dispatchers.IO) {
    val connection = URL(APK).openConnection() as HttpURLConnection
    connection.connectTimeout = 10_000
    connection.readTimeout = 30_000
    connection.setRequestProperty("User-Agent", "RepWise")
    try {
        check(connection.responseCode == 200) { "HTTP ${connection.responseCode}" }
        val size = connection.contentLengthLong
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("RepWise.apk", 0, size).use { out ->
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            done += read
                            if (size > 0) progress(done.toFloat() / size)
                        }
                        check(size < 0 || done == size) { "Download cut off" }
                    }
                    session.fsync(out)
                }
                // Mutable because Android fills the result into this intent.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val result = PendingIntent.getBroadcast(context, id, Intent(context, InstallReceiver::class.java), flags)
                session.commit(result.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    } finally {
        connection.disconnect()
    }
}

/** Asks once each time the app is opened. */
@Composable
fun UpdatePrompt() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var available by rememberSaveable { mutableStateOf(false) }
    var checked by rememberSaveable { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(Unit) {
        if (!checked) {
            available = updateAvailable(context)
            checked = true
        }
    }
    val close = { job?.cancel(); progress = null; error = null; available = false }
    if (available) AlertDialog(close,
        title = { Text("Update available") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(error ?: if (progress == null) "A newer RepWise is ready. Your data stays." else "Downloading")
                progress?.let { LinearProgressIndicator({ it }, Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = {
            TextButton({
                error = null
                progress = 0f
                job = scope.launch {
                    try {
                        install(context) { progress = it }
                        available = false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = "Update failed: ${e.message}"
                    }
                    progress = null
                }
            }, enabled = progress == null) { Text(if (error == null) "Update" else "Try again") }
        },
        dismissButton = { TextButton(close) { Text(if (progress == null) "Later" else "Cancel") } })
}
