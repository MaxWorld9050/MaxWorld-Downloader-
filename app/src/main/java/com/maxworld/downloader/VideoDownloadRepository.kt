package com.maxworld.downloader

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class VideoDownloadItem(
    val id: String,
    val title: String,
    val status: String,
    val progress: Int,
    val etaSeconds: Long,
    val uri: String?,
    val mimeType: String?,
    val filePath: String?,
    val error: String?,
    val createdAt: Long
) {
    val isComplete get() = status == COMPLETED
    val isActive get() = status == QUEUED || status == DOWNLOADING
    companion object {
        const val QUEUED = "queued"
        const val DOWNLOADING = "downloading"
        const val COMPLETED = "completed"
        const val FAILED = "failed"
    }
}

object VideoDownloadRepository {
    private const val PREFS = "maxworld_video_downloads"
    private const val KEY = "items"
    private val lock = Any()
    private val mutableItems = MutableStateFlow<List<VideoDownloadItem>>(emptyList())
    val items: StateFlow<List<VideoDownloadItem>> = mutableItems
    @Volatile private var initialized = false
    private var appContext: Context? = null

    fun initialize(context: Context) = synchronized(lock) {
        if (initialized) return@synchronized
        appContext = context.applicationContext
        val raw = appContext!!.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        mutableItems.value = runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val oldStatus = obj.optString("status", VideoDownloadItem.FAILED)
                    val interrupted = oldStatus == VideoDownloadItem.QUEUED || oldStatus == VideoDownloadItem.DOWNLOADING
                    add(VideoDownloadItem(
                        id = obj.optString("id"),
                        title = obj.optString("title", "ویدیوی دانلودشده"),
                        status = if (interrupted) VideoDownloadItem.FAILED else oldStatus,
                        progress = obj.optInt("progress").coerceIn(0, 100),
                        etaSeconds = 0L,
                        uri = obj.optString("uri").takeIf { it.isNotBlank() },
                        mimeType = obj.optString("mimeType").takeIf { it.isNotBlank() },
                        filePath = obj.optString("filePath").takeIf { it.isNotBlank() },
                        error = if (interrupted) "دانلود با بسته‌شدن برنامه متوقف شده است." else obj.optString("error").takeIf { it.isNotBlank() },
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    ))
                }
            }.sortedByDescending { it.createdAt }
        }.getOrDefault(emptyList())
        initialized = true
        persistLocked()
    }

    fun create(context: Context, id: String): VideoDownloadItem {
        initialize(context)
        val item = VideoDownloadItem(id, "در حال بررسی لینک و استخراج ویدیو…", VideoDownloadItem.QUEUED, 0, 0L, null, null, null, null, System.currentTimeMillis())
        synchronized(lock) {
            mutableItems.value = (listOf(item) + mutableItems.value).take(100)
            persistLocked()
        }
        return item
    }

    fun find(id: String) = mutableItems.value.firstOrNull { it.id == id }

    fun update(id: String, transform: (VideoDownloadItem) -> VideoDownloadItem) = synchronized(lock) {
        if (mutableItems.value.none { it.id == id }) return@synchronized
        mutableItems.value = mutableItems.value.map { if (it.id == id) transform(it) else it }
        persistLocked()
    }

    fun updateProgress(id: String, progress: Float, eta: Long, line: String?) = update(id) { item ->
        item.copy(
            status = VideoDownloadItem.DOWNLOADING,
            progress = progress.toInt().coerceIn(0, 100),
            etaSeconds = eta,
            title = if (item.title == "در حال بررسی لینک و استخراج ویدیو…") {
                line?.takeIf { it.isNotBlank() }?.take(90) ?: "در حال دریافت ویدیو…"
            } else item.title
        )
    }

    fun remove(context: Context, id: String) {
        val item = find(id) ?: return
        item.uri?.let { runCatching { context.contentResolver.delete(Uri.parse(it), null, null) } }
        item.filePath?.let { runCatching { File(it).delete() } }
        synchronized(lock) {
            mutableItems.value = mutableItems.value.filterNot { it.id == id }
            persistLocked()
        }
    }

    private fun persistLocked() {
        val array = JSONArray()
        mutableItems.value.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id); put("title", item.title); put("status", item.status)
                put("progress", item.progress); put("uri", item.uri ?: "")
                put("mimeType", item.mimeType ?: ""); put("filePath", item.filePath ?: "")
                put("error", item.error ?: ""); put("createdAt", item.createdAt)
            })
        }
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(KEY, array.toString())?.apply()
    }
}
