package ru.tgwave.stats.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String?,
    val htmlUrl: String,
    val publishedAt: String?
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(val currentVersion: String) : AppUpdateState
    data class Available(val info: AppUpdateInfo, val showDialog: Boolean = true) : AppUpdateState
    data class Downloading(val info: AppUpdateInfo, val progressPercent: Int) : AppUpdateState
    data class ReadyToInstall(val info: AppUpdateInfo, val apkPath: String) : AppUpdateState
    data class Error(
        val message: String,
        val fallbackUrl: String = AppUpdateChecker.RELEASES_WEB_URL
    ) : AppUpdateState
}

enum class InstallLaunchResult {
    LAUNCHED,
    NEEDS_UNKNOWN_SOURCES_PERMISSION,
    FAILED
}

object AppUpdateChecker {
    const val REPO_API_LATEST = "https://api.github.com/repos/good-mood08/volna-stats/releases/latest"
    const val RELEASES_WEB_URL = "https://github.com/good-mood08/volna-stats/releases/latest"
    const val CHECK_INTERVAL_MS = 6L * 3600_000L

    fun getCurrentVersionName(context: Context): String = runCatching {
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                android.content.pm.PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        pkgInfo.versionName?.takeIf { it.isNotBlank() } ?: "2.1.0"
    }.getOrDefault("2.1.0")

    fun compareSemver(remoteTag: String, localVersion: String): Int {
        fun parseParts(raw: String): List<Int> {
            val cleaned = raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
            return cleaned.split('.').map { seg ->
                seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
            }
        }
        val a = parseParts(remoteTag)
        val b = parseParts(localVersion)
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            val av = a.getOrElse(i) { 0 }
            val bv = b.getOrElse(i) { 0 }
            if (av != bv) return av.compareTo(bv)
        }
        return 0
    }

    suspend fun checkLatestRelease(currentVersionName: String): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(REPO_API_LATEST).openConnection() as? HttpURLConnection)
                ?: error("Не удалось открыть соединение")
            val body = try {
                conn.requestMethod = "GET"
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "VolnaStats/$currentVersionName")
                val code = conn.responseCode
                if (code !in 200..299) error("GitHub вернул код $code")
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }

            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            if (tagName.isBlank()) return@runCatching null
            val versionName = tagName.removePrefix("v").removePrefix("V").trim()
            if (compareSemver(versionName, currentVersionName) <= 0) {
                return@runCatching null
            }

            val htmlUrl = json.optString("html_url", RELEASES_WEB_URL).ifBlank { RELEASES_WEB_URL }
            val releaseNotes = json.optString("body", "").trim()
            val publishedAt = json.optString("published_at", "").takeIf { it.isNotBlank() }

            var apkUrl: String? = null
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        val dl = asset.optString("browser_download_url", "").trim()
                        if (dl.startsWith("http")) {
                            apkUrl = dl
                            break
                        }
                    }
                }
            }

            AppUpdateInfo(
                versionName = versionName,
                tagName = tagName,
                releaseNotes = releaseNotes,
                apkDownloadUrl = apkUrl,
                htmlUrl = htmlUrl,
                publishedAt = publishedAt
            )
        }
    }

    suspend fun downloadUpdateApk(
        context: Context,
        info: AppUpdateInfo,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val initialUrl = info.apkDownloadUrl?.takeIf { it.startsWith("http") }
                ?: error("В релизе нет APK-файла")

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { f ->
                if (f.name.endsWith(".apk", true) || f.name.endsWith(".tmp", true)) {
                    f.delete()
                }
            }

            val safeVersion = info.versionName.replace(Regex("[^0-9A-Za-z._-]"), "_")
            val tmpFile = File(updatesDir, "Volna_${safeVersion}.apk.tmp")
            val finalFile = File(updatesDir, "Volna_${safeVersion}.apk")

            var currentUrl = initialUrl
            var conn: HttpURLConnection? = null
            var hops = 0
            while (hops < 6) {
                val c = (URL(currentUrl).openConnection() as? HttpURLConnection)
                    ?: error("Не удалось открыть загрузку")
                c.instanceFollowRedirects = false
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                c.setRequestProperty("User-Agent", "VolnaStats/${info.versionName}")
                c.setRequestProperty("Accept", "application/octet-stream,*/*")
                val code = c.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc.isNullOrBlank()) error("Пустой редирект загрузки")
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    hops++
                    continue
                }
                if (code !in 200..299) {
                    c.disconnect()
                    error("Ошибка загрузки (HTTP $code)")
                }
                conn = c
                break
            }
            val activeConn = conn ?: error("Слишком много перенаправлений")
            try {
                val totalBytes = activeConn.contentLengthLong
                var downloaded = 0L
                var lastReported = -1
                onProgress(0)
                activeConn.inputStream.use { input ->
                    tmpFile.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct - lastReported >= 2 || pct == 100) {
                                    lastReported = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                onProgress(100)
            } finally {
                activeConn.disconnect()
            }

            if (tmpFile.length() < 100_000L) {
                tmpFile.delete()
                error("Скачанный файл повреждён")
            }
            if (finalFile.exists()) finalFile.delete()
            if (!tmpFile.renameTo(finalFile)) {
                tmpFile.copyTo(finalFile, overwrite = true)
                tmpFile.delete()
            }
            finalFile
        }
    }

    fun installApk(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists()) return InstallLaunchResult.FAILED
        return try {
            if (!context.packageManager.canRequestPackageInstalls()) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(permIntent)
                return InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            InstallLaunchResult.LAUNCHED
        } catch (_: Throwable) {
            InstallLaunchResult.FAILED
        }
    }
}
