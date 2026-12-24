package com.tylor.repwise.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.tylor.repwise.core.releaseVersionCode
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

/** Asks once each time the app is opened. */
@Composable
fun UpdatePrompt() {
    val context = LocalContext.current
    var available by rememberSaveable { mutableStateOf(false) }
    var checked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!checked) {
            available = updateAvailable(context)
            checked = true
        }
    }
    if (available) AlertDialog({ available = false },
        title = { Text("Update available") },
        text = { Text("A newer RepWise is ready. Download it, then open the file to install. Your data stays.") },
        confirmButton = {
            TextButton({
                available = false
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(APK)))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(context, "No browser available", Toast.LENGTH_SHORT).show()
                }
            }) { Text("Update") }
        },
        dismissButton = { TextButton({ available = false }) { Text("Later") } })
}
