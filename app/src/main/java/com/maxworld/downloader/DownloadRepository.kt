package com.maxworld.downloader

import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.webkit.URLUtil
import java.net.URLDecoder

data class DownloadEntry(
    val id: Long,
    val title: String,
    val description: String,
    val mimeType: String?,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val status: Int,
    val reason: Int,
    val localUri: String?
) {
    val progress: Int
        get() = if (totalBytes > 0) ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100) else 0
    val isComplete: Boolean get() = status == DownloadManager.STATUS_SUCCESSFUL
    val isRunning: Boolean get() = status == DownloadManager.STATUS_RUNNING || status == DownloadManager.STATUS_PENDING
}

object DownloadRepository {
    fun enqueue(
        context: Context,
        rawUrl: String,
        titleHint: String? = null,
        userAgent: String? = null,
        cookie: String? = null,
        mimeType: String? = null
    ): Long {
        val url = rawUrl.trim()
        val parsed = Uri.parse(url)
        require(parsed.scheme.equals("https", true) || parsed.scheme.equals("http", true)) {
            "لینک باید با http:// یا https:// شروع شود."
        }
        require(!parsed.host.isNullOrBlank()) { "آدرس واردشده معتبر نیست." }

        val guessed = URLUtil.guessFileName(url, null, mimeType)
        val safeName = sanitizeFileName(titleHint?.takeIf { it.isNotBlank() } ?: guessed)
        val request = DownloadManager.Request(Uri.parse(url)).apply {
            setTitle(safeName)
            setDescription("MAXWORLD DOWNLOADER")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setAllowedOverMetered(true)
            setAllowedOverRoaming(false)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    "MaxWorldDownloader/$safeName"
                )
            } else {
                setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, safeName)
            }
            userAgent?.takeIf { it.isNotBlank() }?.let { addRequestHeader("User-Agent", it) }
            cookie?.takeIf { it.isNotBlank() }?.let { addRequestHeader("Cookie", it) }
        }
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        return manager.enqueue(request)
    }

    fun queryAll(context: Context): List<DownloadEntry> {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val cursor = manager.query(DownloadManager.Query()) ?: return emptyList()
        return cursor.use { c ->
            val result = ArrayList<DownloadEntry>(c.count)
            while (c.moveToNext()) result += c.toEntry()
            result.sortedByDescending { it.id }
        }
    }

    fun remove(context: Context, id: Long): Boolean {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        return manager.remove(id) > 0
    }

    fun contentUri(context: Context, id: Long): Uri? {
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        return runCatching { manager.getUriForDownloadedFile(id) }.getOrNull()
    }

    private fun Cursor.toEntry(): DownloadEntry {
        fun string(column: String): String? {
            val index = getColumnIndex(column)
            return if (index >= 0 && !isNull(index)) getString(index) else null
        }
        fun long(column: String): Long {
            val index = getColumnIndex(column)
            return if (index >= 0 && !isNull(index)) getLong(index) else 0L
        }
        return DownloadEntry(
            id = long(DownloadManager.COLUMN_ID),
            title = string(DownloadManager.COLUMN_TITLE) ?: "فایل دانلودی",
            description = string(DownloadManager.COLUMN_DESCRIPTION) ?: "",
            mimeType = string(DownloadManager.COLUMN_MEDIA_TYPE),
            downloadedBytes = long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
            totalBytes = long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES),
            status = long(DownloadManager.COLUMN_STATUS).toInt(),
            reason = long(DownloadManager.COLUMN_REASON).toInt(),
            localUri = string(DownloadManager.COLUMN_LOCAL_URI)
        )
    }

    private fun sanitizeFileName(value: String): String {
        val decoded = runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrDefault(value)
        val safe = decoded.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001F<>:\"/\\\\|?*]"), "_")
            .trim('.', ' ')
            .take(140)
        return safe.ifBlank { "maxworld_download_${System.currentTimeMillis()}" }
    }
}
