package jp.usuiensan.taxijokemeter.ui.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import jp.usuiensan.taxijokemeter.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Release tag is v<versionName>.<run_number> and versionCode is the run number. */
fun parseReleaseVersionCode(tag: String): Int? {
    val parts = tag.trim().removePrefix("v").split('.')
    if (parts.size != 3) return null
    return parts[2].toIntOrNull()
}

fun isNewerRelease(tag: String, currentVersionCode: Int): Boolean {
    val latest = parseReleaseVersionCode(tag) ?: return false
    return latest > currentVersionCode
}

data class UpdateInfo(val tag: String, val apkUrl: String)

private const val PREFS = "self_update"
private const val KEY_LAST_CHECK = "last_check_ms"
private const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000

suspend fun fetchLatestUpdate(): UpdateInfo? = withContext(Dispatchers.IO) {
    runCatching {
        val conn = URL("https://api.github.com/repos/Usuiensan/taxi-joke-meter/releases/latest")
            .openConnection() as HttpURLConnection
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "taxi-joke-meter")
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        if (conn.responseCode != 200) return@withContext null
        val json = JSONObject(conn.inputStream.bufferedReader().readText())
        val tag = json.optString("tag_name")
        if (!isNewerRelease(tag, BuildConfig.VERSION_CODE)) return@withContext null
        val assets = json.optJSONArray("assets") ?: return@withContext null
        var apkUrl: String? = null
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            if (asset.optString("name").endsWith(".apk")) {
                apkUrl = asset.optString("browser_download_url")
                break
            }
        }
        apkUrl?.let { UpdateInfo(tag, it) }
    }.getOrNull()
}

private suspend fun downloadApk(context: Context, url: String, onProgress: (Float) -> Unit): File? =
    withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val file = File(dir, "taxi-joke-meter.apk")
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "taxi-joke-meter")
            conn.connectTimeout = 15_000
            conn.readTimeout = 60_000
            if (conn.responseCode != 200) return@withContext null
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) withContext(Dispatchers.Main) { onProgress(done.toFloat() / total) }
                    }
                }
            }
            file
        }.getOrNull()
    }

private fun installApk(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    context.startActivity(Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    })
}

/** Checks GitHub Releases at most once a day; failures are silent. */
@Composable
fun SelfUpdateChecker() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    var progress by remember { mutableFloatStateOf(-1f) }
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(KEY_LAST_CHECK, 0L) < CHECK_INTERVAL_MS) return@LaunchedEffect
        prefs.edit().putLong(KEY_LAST_CHECK, now).apply()
        update = fetchLatestUpdate()
    }

    val info = update
    if (info != null && !dismissed) {
        AlertDialog(
            onDismissRequest = { if (progress < 0f) dismissed = true },
            title = { Text("新しいバージョンがあります") },
            text = {
                if (progress >= 0f) {
                    LinearProgressIndicator(progress = { progress })
                } else {
                    Text("${info.tag} が公開されています。ダウンロードして更新しますか？")
                }
            },
            confirmButton = {
                if (progress < 0f) {
                    TextButton(onClick = {
                        if (!context.packageManager.canRequestPackageInstalls()) {
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                                    .setData(Uri.parse("package:${context.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                            return@TextButton
                        }
                        progress = 0f
                        scope.launch {
                            val file = downloadApk(context, info.apkUrl) { progress = it }
                            progress = -1f
                            if (file != null) installApk(context, file) else dismissed = true
                        }
                    }) { Text("更新する") }
                }
            },
            dismissButton = {
                if (progress < 0f) TextButton(onClick = { dismissed = true }) { Text("あとで") }
            }
        )
    }
}
