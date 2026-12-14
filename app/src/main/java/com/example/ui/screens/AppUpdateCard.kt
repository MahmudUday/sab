package com.example.ui.screens

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.SabTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private data class SabRelease(
    val tag: String,
    val versionCode: Int,
    val apkUrl: String,
    val notes: String
)

@Composable
fun AppUpdateCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = SabTheme.colors
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Check GitHub for the latest signed release.") }
    var downloadedApk by remember { mutableStateOf<Uri?>(null) }
    var latestRelease by remember { mutableStateOf<SabRelease?>(null) }

    LiquidGlassCard(
        shape = MaterialTheme.shapes.large,
        elevated = true,
        accentBorderColor = colors.accent.copy(alpha = 0.42f),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Icon(Icons.Outlined.SystemUpdate, contentDescription = "App updates", tint = colors.accentSoft, modifier = Modifier.size(21.dp))
                Column {
                    Text("App Updates", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Current version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            latestRelease?.let { release ->
                Text("Latest: ${release.tag}", style = MaterialTheme.typography.labelLarge, color = colors.accent)
                if (release.notes.isNotBlank()) {
                    Text(release.notes.take(500), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    enabled = !checking,
                    onClick = {
                        scope.launch {
                            checking = true
                            downloadedApk = null
                            try {
                                val release = withContext(Dispatchers.IO) { fetchLatestSabRelease() }
                                latestRelease = release
                                if (release.versionCode <= BuildConfig.VERSION_CODE) {
                                    status = "You're up to date. No newer release is available."
                                } else {
                                    status = "New version found. Downloading signed APK…"
                                    val uri = withContext(Dispatchers.IO) { downloadSabApk(context, release) }
                                    downloadedApk = uri
                                    val installerOpened = launchSabInstaller(context, uri)
                                    status = if (installerOpened) {
                                        "Download complete. Confirm installation in Android."
                                    } else {
                                        "APK downloaded. Allow SAB to install unknown apps, return here, then tap Install Update."
                                    }
                                }
                            } catch (error: CancellationException) {
                                throw error
                            } catch (error: Exception) {
                                status = "Update check failed: ${error.message?.take(140) ?: "Please try again."}"
                            } finally {
                                checking = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.accent, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    if (checking) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Text("Check for Updates")
                    }
                }
                downloadedApk?.let { apk ->
                    OutlinedButton(onClick = {
                        val installerOpened = launchSabInstaller(context, apk)
                        if (!installerOpened) {
                            status = "Enable Allow from this source for SAB, return here, then tap Install Update again."
                        }
                    }) {
                        Text("Install Update")
                    }
                }
            }
            Text(
                "Updates install over the existing app when the release uses the same signing key. Your local employee data is kept.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun fetchLatestSabRelease(): SabRelease {
    var apiFailure: Exception? = null
    try {
        return fetchLatestSabReleaseFromApi()
    } catch (error: Exception) {
        apiFailure = error
    }

    // Some mobile networks or GitHub API rate-limit responses can block api.github.com
    // (including HTTP 430). Fall back to GitHub's public latest-release redirect.
    try {
        return fetchLatestSabReleaseFromWeb()
    } catch (fallbackError: Exception) {
        val apiMessage = apiFailure?.message?.take(80) ?: "API unavailable"
        val webMessage = fallbackError.message?.take(80) ?: "release page unavailable"
        throw IllegalStateException("GitHub update check failed ($apiMessage; fallback: $webMessage)")
    }
}

private fun fetchLatestSabReleaseFromApi(): SabRelease {
    val connection = (URL("https://api.github.com/repos/MahmudUday/sab/releases/latest").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15000
        readTimeout = 20000
        instanceFollowRedirects = true
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        setRequestProperty("User-Agent", "Electroplating-SAB-Android")
    }
    try {
        val responseCode = connection.responseCode
        if (responseCode !in 200..299) {
            throw IllegalStateException(if (responseCode == 404) "No published release yet." else "GitHub API returned HTTP $responseCode.")
        }
        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        val tag = json.optString("tag_name")
        val versionCode = Regex("(\\d+)$").find(tag)?.groupValues?.get(1)?.toIntOrNull()
            ?: throw IllegalStateException("Release tag has no version number.")
        val assets = json.optJSONArray("assets") ?: throw IllegalStateException("Release has no APK asset.")
        var apkUrl: String? = null
        for (index in 0 until assets.length()) {
            val asset = assets.getJSONObject(index)
            val name = asset.optString("name")
            if (name.endsWith(".apk", ignoreCase = true)) {
                apkUrl = asset.optString("browser_download_url").takeIf { it.startsWith("https://") }
                if (apkUrl != null) break
            }
        }
        return SabRelease(tag, versionCode, apkUrl ?: throw IllegalStateException("No downloadable APK attached to the latest release."), json.optString("body"))
    } finally {
        connection.disconnect()
    }
}

private fun fetchLatestSabReleaseFromWeb(): SabRelease {
    val connection = (URL("https://github.com/MahmudUday/sab/releases/latest").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15000
        readTimeout = 20000
        instanceFollowRedirects = true
        setRequestProperty("Accept", "text/html")
        setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) Electroplating-SAB-Android")
    }
    try {
        val responseCode = connection.responseCode
        if (responseCode !in 200..299) {
            throw IllegalStateException("GitHub release page returned HTTP $responseCode.")
        }
        val finalPath = connection.url.path
        val tag = Regex("/releases/tag/([^/]+)").find(finalPath)?.groupValues?.get(1)
            ?: throw IllegalStateException("Could not identify the latest release tag.")
        val versionCode = Regex("(\\d+)$").find(tag)?.groupValues?.get(1)?.toIntOrNull()
            ?: throw IllegalStateException("Release tag has no version number.")
        // GitHub resolves this stable URL to the APK attached to the latest release.
        val apkUrl = "https://github.com/MahmudUday/sab/releases/latest/download/app-release.apk"
        return SabRelease(tag, versionCode, apkUrl, "")
    } finally {
        connection.disconnect()
    }
}

private suspend fun downloadSabApk(context: Context, release: SabRelease): Uri {
    val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    val request = DownloadManager.Request(Uri.parse(release.apkUrl))
        .setTitle("Electroplating SAB ${release.tag}")
        .setDescription("Downloading app update")
        .setMimeType("application/vnd.android.package-archive")
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setAllowedOverMetered(true)
        .setAllowedOverRoaming(true)
        .setDestinationInExternalFilesDir(context, android.os.Environment.DIRECTORY_DOWNLOADS, "sab-${release.tag}.apk")
    val id = manager.enqueue(request)
    var completed = false
    try {
        repeat(600) {
            currentCoroutineContext().ensureActive()
            val query = DownloadManager.Query().setFilterById(id)
            manager.query(query)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    when (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            val uri = manager.getUriForDownloadedFile(id)
                                ?: throw IllegalStateException("Downloaded APK could not be opened.")
                            completed = true
                            return uri
                        }
                        DownloadManager.STATUS_FAILED -> {
                            val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                            throw IllegalStateException("APK download failed (code $reason).")
                        }
                    }
                }
            }
            delay(1000)
        }
        throw IllegalStateException("Download timed out. Please retry.")
    } finally {
        // Settings can leave composition while a download is running. Do not leave
        // an orphaned DownloadManager job behind when its coroutine is cancelled.
        if (!completed) manager.remove(id)
    }
}

private fun launchSabInstaller(context: Context, apkUri: Uri): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
        val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(settingsIntent)
        return false
    }
    val installIntent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(apkUri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(installIntent)
    return true
}
