package com.maxworld.downloader

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import android.graphics.Color

class MediaPreviewActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val mediaUri = intent.data
        if (mediaUri == null) {
            Toast.makeText(this, "فایل رسانه‌ای پیدا نشد.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "MAXWORLD MEDIA PLAYER" }
        val mimeType = intent.getStringExtra(EXTRA_MIME_TYPE).orEmpty()

        window.statusBarColor = Color.rgb(8, 13, 18)
        window.navigationBarColor = Color.rgb(8, 13, 18)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        val titleView = TextView(this).apply {
            text = if (mimeType.startsWith("audio/")) "♫  $title" else title
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(16, 14, 16, 14)
            maxLines = 2
        }
        root.addView(
            titleView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val videoView = VideoView(this)
        root.addView(
            videoView,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        val controller = MediaController(this).apply {
            setAnchorView(root)
        }
        videoView.setMediaController(controller)
        videoView.setVideoURI(mediaUri)
        videoView.setOnPreparedListener { player ->
            player.isLooping = false
            videoView.start()
        }
        videoView.setOnErrorListener { _, _, _ ->
            Toast.makeText(
                this,
                "پخش این قالب رسانه‌ای توسط دستگاه پشتیبانی نمی‌شود.",
                Toast.LENGTH_LONG
            ).show()
            finish()
            true
        }

        setContentView(root)
    }

    companion object {
        const val EXTRA_TITLE = "com.maxworld.downloader.extra.MEDIA_TITLE"
        const val EXTRA_MIME_TYPE = "com.maxworld.downloader.extra.MEDIA_MIME"
    }
}
