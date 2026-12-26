package com.maxworld.downloader

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val notes: String,
    val downloadUrl: String,
    val assetName: String,
    val sha256: String?
)

object ReleaseUpdater {
    private fun apiUrl() = "https://api.github.com/repos/${BuildConfig.UPDATE_REPOSITORY}/releases/latest"

    suspend fun checkLatest(context: Context): ReleaseInfo? = withContext(Dispatchers.IO) {
        val json = readJson(apiUrl())
        if (json.optBoolean("draft", false) || json.optBoolean("prerelease", false)) return@withContext null
        val tag = json.optString("tag_name").trim()
        if (tag.isBlank() || compareVersions(tag, BuildConfig.VERSION_NAME) <= 0) return@withContext null

        val assets = json.optJSONArray("assets") ?: return@withContext null
        var selected: JSONObject? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            if (name.endsWith(".apk", ignoreCase = true) &&
                name.startsWith("MaxWorldDownloader", ignoreCase = true)
            ) {
                selected = asset
                break
            }
        }
        val asset = selected ?: return@withContext null
        val url = asset.optString("browser_download_url")
        if (!url.startsWith("https://")) return@withContext null
        val digest = asset.optString("digest").takeIf { it.startsWith("sha256:", true) }
            ?.substringAfter(':')
        ReleaseInfo(
            tagName = tag,
            releaseName = json.optString("name").ifBlank { tag },
            notes = json.optString("body").ifBlank { "تغییرات این نسخه اعلام نشده است." },
            downloadUrl = url,
            assetName = asset.optString("name"),
            sha256 = digest
        )
    }

    suspend fun downloadAndVerify(context: Context, release: ReleaseInfo): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val output = File(dir, "MaxWorldDownloader-update.apk")
        val temporary = File(dir, "MaxWorldDownloader-update.apk.part")
        val connection = (URL(release.downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 45_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "MAXWORLD-DOWNLOADER/${BuildConfig.VERSION_NAME}")
            setRequestProperty("Accept", "application/octet-stream")
        }
        try {
            connection.connect()
            check(connection.responseCode in 200..299) {
                "دانلود آپدیت ناموفق بود (HTTP ${connection.responseCode})."
            }
            connection.inputStream.use { input ->
                FileOutputStream(temporary).use { outputStream ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        outputStream.write(buffer, 0, count)
                    }
                    outputStream.fd.sync()
                }
            }
        } finally {
            connection.disconnect()
        }

        check(temporary.exists() && temporary.length() > 128 * 1024) {
            "فایل APK ناقص یا نامعتبر است."
        }
        release.sha256?.let { expected ->
            val actual = sha256(temporary)
            check(actual.equals(expected, ignoreCase = true)) {
                "بررسی SHA-256 فایل آپدیت ناموفق بود."
            }
        }
        verifySameSigningCertificate(context, temporary)
        if (output.exists()) output.delete()
        check(temporary.renameTo(output)) { "ذخیره فایل آپدیت انجام نشد." }
        output
    }

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun canRequestInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    private fun readJson(address: String): JSONObject {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 20_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "MAXWORLD-DOWNLOADER/${BuildConfig.VERSION_NAME}")
        }
        try {
            check(connection.responseCode in 200..299) {
                "بررسی نسخهٔ جدید ممکن نشد (HTTP ${connection.responseCode})."
            }
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun verifySameSigningCertificate(context: Context, apk: File) {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val installedPackage = context.packageManager.getPackageInfo(
            context.packageName,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) flags else PackageManager.GET_SIGNATURES
        )
        val candidatePackage = context.packageManager.getPackageArchiveInfo(
            apk.absolutePath,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) flags else PackageManager.GET_SIGNATURES
        )
        check(candidatePackage?.packageName == context.packageName) {
            "بستهٔ APK به برنامهٔ MAXWORLD DOWNLOADER تعلق ندارد."
        }
        val installedSignatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            installedPackage.signingInfo?.apkContentsSigners
        } else {
            legacySignatures(installedPackage)
        }
        val candidateSignatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            candidatePackage?.signingInfo?.apkContentsSigners
        } else {
            candidatePackage?.let { legacySignatures(it) }
        }
        check(!installedSignatures.isNullOrEmpty() && !candidateSignatures.isNullOrEmpty()) {
            "گواهی امضای APK قابل خواندن نیست؛ نصب آپدیت متوقف شد."
        }
        val installedHashes = installedSignatures!!.map { sha256(it.toByteArray()) }.toSet()
        val candidateHashes = candidateSignatures!!.map { sha256(it.toByteArray()) }.toSet()
        check(installedHashes == candidateHashes) {
            "امضای APK با نسخهٔ نصب‌شده یکی نیست؛ برای امنیت، آپدیت نصب نشد."
        }
    }

    @Suppress("DEPRECATION")
    private fun legacySignatures(info: android.content.pm.PackageInfo) = info.signatures

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun compareVersions(leftRaw: String, rightRaw: String): Int {
        fun parts(value: String) = value.trim().removePrefix("v").substringBefore('-')
            .split('.').map { it.toIntOrNull() ?: 0 }
        val left = parts(leftRaw)
        val right = parts(rightRaw)
        for (i in 0 until maxOf(left.size, right.size)) {
            val a = left.getOrElse(i) { 0 }
            val b = right.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }
}
