package com.maxworld.downloader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import dev.ffmpegkit_maintained.ytdlp.DownloadProgressCallback
import dev.ffmpegkit_maintained.ytdlp.LogCallback
import dev.ffmpegkit_maintained.ytdlp.YtDlp
import dev.ffmpegkit_maintained.ytdlp.YtDlpRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

class YtDlpDownloadService : Service() {
    private data class JobData(val id: String, val url: String, val userAgent: String?, val cookie: String?, val referer: String?)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = ArrayDeque<JobData>()
    private val lock = Any()
    @Volatile private var workerRunning = false
    @Volatile private var foregroundStarted = false
    @Volatile private var latestStartId = 0

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        if (!foregroundStarted) {
            startForeground(NOTIFICATION_ID, notification("آماده‌سازی موتور ویدیو…", 0, true))
            foregroundStarted = true
        }
        if (intent?.action != ACTION_DOWNLOAD) {
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        val id = intent.getStringExtra(EXTRA_ID)
        val url = intent.getStringExtra(EXTRA_URL)
        if (id.isNullOrBlank() || url.isNullOrBlank()) {
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        synchronized(lock) {
            queue.addLast(JobData(id, url, intent.getStringExtra(EXTRA_UA), intent.getStringExtra(EXTRA_COOKIE), intent.getStringExtra(EXTRA_REFERER)))
            if (!workerRunning) {
                workerRunning = true
                scope.launch { drainQueue() }
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun drainQueue() {
        while (true) {
            val next = synchronized(lock) {
                if (queue.isEmpty()) { workerRunning = false; null } else queue.removeFirst()
            }
            if (next == null) {
                val stopId = latestStartId
                withContext(Dispatchers.Main) {
                    if (foregroundStarted) { stopForeground(STOP_FOREGROUND_REMOVE); foregroundStarted = false }
                    stopSelfResult(stopId)
                }
                return
            }
            downloadOne(next)
        }
    }

    private suspend fun downloadOne(job: JobData) {
        VideoDownloadRepository.update(job.id) { it.copy(status = VideoDownloadItem.DOWNLOADING, title = "در حال استخراج ویدیو…", error = null) }
        notifyProgress("در حال استخراج ویدیو…", 0, true)
        val taskDirectory = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir, "video-engine/" + job.id)
        try {
            if (!taskDirectory.exists() && !taskDirectory.mkdirs()) throw IOException("ساخت پوشهٔ موقت دانلود ممکن نشد.")
            YtDlp.init(applicationContext)
            val request = YtDlpRequest(job.url)
                .setOutputTemplate(File(taskDirectory, "%(title)s.%(ext)s").absolutePath)
                .addOption("-f", "best")
                .addOption("--no-playlist")
                .addOption("--restrict-filenames")
                .addOption("--newline")
            job.userAgent?.takeIf { it.isNotBlank() }?.let { request.addOption("--user-agent", it) }
            writeCookiesFile(job, taskDirectory)?.let { request.addOption("--cookies", it.absolutePath) }
            job.referer?.takeIf { it.isNotBlank() }?.let { request.addOption("--add-header", "Referer: " + it) }

            val lastError = AtomicReference("")
            val response = YtDlp.executeDebug(
                request,
                LogCallback { level, message -> if (level.equals("ERROR", true)) lastError.set(message) },
                DownloadProgressCallback { progress, eta, line ->
                    VideoDownloadRepository.updateProgress(job.id, progress, eta, line)
                    notifyProgress("در حال دریافت ویدیو…", progress.toInt().coerceIn(0, 100), true)
                }
            ).get()
            if (!response.isSuccess) throw IOException(lastError.get().ifBlank { "موتور استخراج نتوانست ویدیو را دریافت کند." })

            val mediaFile = taskDirectory.walkTopDown()
                .filter { it.isFile && !it.name.endsWith(".part", true) }
                .filter { isRealVideoFile(it) }
                .maxByOrNull { it.lastModified() }
                ?: throw IOException("این لینک ویدیوی قابل استخراجی برنگرداند؛ فایل صفحه یا PHP ذخیره نشد.")

            val stored = saveToMediaLibrary(mediaFile, mimeTypeFor(mediaFile.extension))
            VideoDownloadRepository.update(job.id) {
                it.copy(
                    title = mediaFile.nameWithoutExtension.ifBlank { "ویدیوی دانلودشده" },
                    status = VideoDownloadItem.COMPLETED, progress = 100, etaSeconds = 0,
                    uri = stored.first.toString(), mimeType = stored.second, filePath = stored.third, error = null
                )
            }
            mediaFile.delete()
            taskDirectory.deleteRecursively()
            notifyProgress("دانلود ویدیو تکمیل شد", 100, false)
        } catch (error: Throwable) {
            val message = error.cause?.message?.takeIf { it.isNotBlank() } ?: error.message.orEmpty()
            VideoDownloadRepository.update(job.id) {
                it.copy(status = VideoDownloadItem.FAILED, etaSeconds = 0, error = friendlyError(message), title = "دانلود ویدیو ناموفق بود")
            }
            taskDirectory.deleteRecursively()
            notifyProgress("دانلود ناموفق بود", 0, false)
        }
    }

    private fun writeCookiesFile(job: JobData, directory: File): File? {
        val rawCookie = job.cookie?.takeIf { it.isNotBlank() } ?: return null
        val uri = Uri.parse(job.url)
        val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        val secure = if (uri.scheme.equals("https", true)) "TRUE" else "FALSE"
        val rows = rawCookie.split(';').mapNotNull { part ->
            val separator = part.indexOf('=')
            if (separator <= 0) return@mapNotNull null
            val name = part.substring(0, separator).trim()
            val value = part.substring(separator + 1).trim()
            if (name.isBlank() || value.any { it == '\\t' || it == '\\r' || it == '\\n' }) {
                null
            } else {
                "$host\\tFALSE\\t/\\t$secure\\t0\\t$name\\t$value"
            }
        }
        if (rows.isEmpty()) return null
        val file = File(directory, "cookies.txt")
        file.writeText("# Netscape HTTP Cookie File\\n" + rows.joinToString("\\n", postfix = "\\n"))
        return file
    }

    private fun saveToMediaLibrary(file: File, mime: String): Triple<Uri, String, String?> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Video.Media.MIME_TYPE, mime)
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/MAXWORLD DOWNLOADER")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("ساخت فایل ویدیو در حافظهٔ دستگاه ممکن نشد.")
            try {
                contentResolver.openOutputStream(uri, "w")?.use { out -> file.inputStream().use { input -> input.copyTo(out) } }
                    ?: throw IOException("نوشتن فایل ویدیو در حافظه ممکن نشد.")
                contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                return Triple(uri, mime, null)
            } catch (error: Throwable) {
                contentResolver.delete(uri, null, null)
                throw error
            }
        }
        val dir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir, "MAXWORLD DOWNLOADER").apply { mkdirs() }
        val destination = File(dir, file.name)
        file.copyTo(destination, overwrite = true)
        return Triple(FileProvider.getUriForFile(this, packageName + ".fileprovider", destination), mime, destination.absolutePath)
    }

    private fun isRealVideoFile(file: File): Boolean {
        if (file.extension.lowercase() !in setOf("mp4", "m4v", "mov", "mkv", "webm", "avi", "flv", "ts", "mts", "m2ts", "mpeg", "mpg", "3gp", "ogv")) return false
        if (file.length() < 1024L) return false
        return runCatching {
            RandomAccessFile(file, "r").use { input ->
                val h = ByteArray(minOf(384L, file.length()).toInt())
                input.readFully(h)
                fun textAt(offset: Int, text: String): Boolean =
                    offset + text.length <= h.size && text.indices.all { h[offset + it].toInt().toChar() == text[it] }
                val mp4 = textAt(4, "ftyp")
                val ebml = h.size >= 4 && h[0] == 0x1A.toByte() && h[1] == 0x45.toByte() && h[2] == 0xDF.toByte() && h[3] == 0xA3.toByte()
                val avi = textAt(0, "RIFF") && textAt(8, "AVI ")
                val flv = textAt(0, "FLV")
                val ogg = textAt(0, "OggS")
                val ts = h.isNotEmpty() && h[0] == 0x47.toByte() && (h.size < 193 || h[188] == 0x47.toByte())
                val mpeg = h.size >= 4 && h[0] == 0.toByte() && h[1] == 0.toByte() && h[2] == 1.toByte() &&
                    (h[3] == 0xBA.toByte() || h[3] == 0xB3.toByte())
                mp4 || ebml || avi || flv || ogg || ts || mpeg
            }
        }.getOrDefault(false)
    }

    private fun mimeTypeFor(ext: String): String = when (ext.lowercase()) {
        "webm" -> "video/webm"; "mkv" -> "video/x-matroska"; "avi" -> "video/x-msvideo"
        "flv" -> "video/x-flv"; "ts", "mts", "m2ts" -> "video/mp2t"; "ogv" -> "video/ogg"
        "3gp" -> "video/3gpp"; "mov" -> "video/quicktime"; else -> "video/mp4"
    }

    private fun friendlyError(message: String): String {
        val lower = message.lowercase()
        return when {
            lower.contains("unsupported url") || lower.contains("no video formats") || lower.contains("requested format is not available") ->
                "از این صفحه ویدیوی قابل استخراجی پیدا نشد. فایل HTML یا PHP ذخیره نشده است."
            lower.contains("ffmpeg") ->
                "این سایت فقط فرمت‌های جداگانهٔ صدا و تصویر را ارائه می‌کند و ادغام آن‌ها در این نسخه ممکن نیست."
            lower.contains("private") || lower.contains("login") || lower.contains("sign in") || lower.contains("authentication") ->
                "این ویدیو خصوصی است یا ورود به حساب لازم دارد. از مرورگر داخلی وارد سایت شو و دوباره امتحان کن."
            lower.contains("403") || lower.contains("forbidden") || lower.contains("blocked") ->
                "سایت درخواست دانلود را مسدود کرد؛ ممکن است ورود به حساب یا دسترسی دیگری لازم باشد."
            message.isBlank() -> "موتور نتوانست ویدیو را از این لینک استخراج کند."
            else -> message.replace(Regex("\\s+"), " ").take(220)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "MAXWORLD video downloads", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "وضعیت دانلود ویدیوها" }
            )
        }
    }

    private fun notification(text: String, progress: Int, ongoing: Boolean): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("MAXWORLD DOWNLOADER")
            .setContentText(text)
            .setProgress(100, progress, progress == 0)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()

    private fun notifyProgress(text: String, progress: Int, ongoing: Boolean) {
        if (foregroundStarted) getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(text, progress, ongoing))
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        private const val CHANNEL_ID = "maxworld_video_downloads"
        private const val NOTIFICATION_ID = 5901
        private const val ACTION_DOWNLOAD = "com.maxworld.downloader.ACTION_DOWNLOAD_VIDEO"
        private const val EXTRA_ID = "download_id"
        private const val EXTRA_URL = "download_url"
        private const val EXTRA_UA = "download_user_agent"
        private const val EXTRA_COOKIE = "download_cookie"
        private const val EXTRA_REFERER = "download_referer"

        fun enqueue(context: Context, url: String, userAgent: String? = null, cookie: String? = null, referer: String? = null): VideoDownloadItem {
            val normalized = url.trim()
            val parsed = Uri.parse(normalized)
            require(parsed.scheme.equals("https", true) || parsed.scheme.equals("http", true)) { "آدرس باید با http:// یا https:// شروع شود." }
            require(!parsed.host.isNullOrBlank()) { "آدرس واردشده معتبر نیست." }
            val id = UUID.randomUUID().toString()
            val item = VideoDownloadRepository.create(context, id)
            val serviceIntent = Intent(context, YtDlpDownloadService::class.java).apply {
                action = ACTION_DOWNLOAD
                putExtra(EXTRA_ID, id); putExtra(EXTRA_URL, normalized)
                putExtra(EXTRA_UA, userAgent); putExtra(EXTRA_COOKIE, cookie); putExtra(EXTRA_REFERER, referer)
            }
            try {
                ContextCompat.startForegroundService(context, serviceIntent)
            } catch (error: Throwable) {
                VideoDownloadRepository.update(id) { it.copy(status = VideoDownloadItem.FAILED, title = "شروع دانلود ناموفق بود", error = error.message ?: "سرویس دانلود اجرا نشد.") }
                throw error
            }
            return item
        }
    }
}
