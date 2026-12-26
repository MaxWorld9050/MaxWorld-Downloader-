package com.maxworld.downloader

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val Night = Color(0xFF080D12)
private val Panel = Color(0xFF111A22)
private val PanelSoft = Color(0xFF17232D)
private val Mint = Color(0xFF24E4C5)
private val MintDim = Color(0xFF153D3A)
private val TextMain = Color(0xFFF2F7F8)
private val TextMuted = Color(0xFF8EA1AA)
private val Danger = Color(0xFFFF6B78)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(8, 13, 18)
        window.navigationBarColor = android.graphics.Color.rgb(8, 13, 18)
        setContent { MaxWorldTheme { DownloaderApp() } }
    }
}

@Composable
private fun MaxWorldTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Mint, onPrimary = Night, secondary = Color(0xFF7EEBDD),
            background = Night, surface = Panel, onBackground = TextMain,
            onSurface = TextMain, error = Danger
        ),
        content = content
    )
}

@Composable
private fun DownloaderApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var url by rememberSaveable { mutableStateOf("") }
    var downloads by remember { mutableStateOf(emptyList<DownloadEntry>()) }
    var release by remember { mutableStateOf<ReleaseInfo?>(null) }
    var checking by remember { mutableStateOf(false) }
    var updating by remember { mutableStateOf(false) }
    var updateMessage by remember { mutableStateOf("برای دریافت آخرین نسخه آماده است.") }
    var pendingApk by remember { mutableStateOf<File?>(null) }
    var pendingDelete by remember { mutableStateOf<DownloadEntry?>(null) }

    val installSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { }

    suspend fun refreshDownloads() {
        downloads = withContext(Dispatchers.IO) { DownloadRepository.queryAll(context) }
    }

    fun enqueueDownload(
        sourceUrl: String,
        title: String? = null,
        userAgent: String? = null,
        cookie: String? = null,
        mimeType: String? = null
    ) {
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    DownloadRepository.enqueue(context, sourceUrl, title, userAgent, cookie, mimeType)
                }
            }.onSuccess {
                snackbar.showSnackbar("دانلود به صف اضافه شد")
                selectedTab = 2
                refreshDownloads()
            }.onFailure {
                snackbar.showSnackbar(it.message ?: "افزودن دانلود ناموفق بود")
            }
        }
    }

    fun checkForUpdate(showResult: Boolean) {
        scope.launch {
            checking = true
            val result = runCatching { ReleaseUpdater.checkLatest(context) }
            result.onSuccess { latest ->
                release = latest
                updateMessage = if (latest == null) "برنامه به‌روز است." else "نسخهٔ ${latest.tagName} در دسترس است."
                if (showResult) snackbar.showSnackbar(updateMessage)
            }.onFailure {
                updateMessage = it.message ?: "بررسی نسخهٔ جدید ناموفق بود."
                if (showResult) snackbar.showSnackbar(updateMessage)
            }
            checking = false
        }
    }

    LaunchedEffect(Unit) {
        refreshDownloads()
        checkForUpdate(showResult = false)
        while (true) {
            delay(1800)
            refreshDownloads()
        }
    }

    Scaffold(
        containerColor = Night,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = Panel, contentColor = TextMain) {
                val tabs = listOf(
                    Triple("خانه", Icons.Rounded.CloudDownload, 0),
                    Triple("مرورگر", Icons.Rounded.Language, 1),
                    Triple("دانلودها", Icons.Rounded.Folder, 2),
                    Triple("تنظیمات", Icons.Rounded.Settings, 3)
                )
                tabs.forEach { (label, icon, index) ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Mint, selectedTextColor = Mint,
                            indicatorColor = MintDim, unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when (selectedTab) {
                0 -> HomeScreen(
                    url = url, onUrlChange = { url = it },
                    activeCount = downloads.count { it.isRunning },
                    completedCount = downloads.count { it.isComplete },
                    onDownload = { enqueueDownload(url); url = "" },
                    onOpenBrowser = { selectedTab = 1 }
                )
                1 -> BrowserScreen { address, fileName, agent, cookie, mime ->
                    enqueueDownload(address, fileName, agent, cookie, mime)
                }
                2 -> DownloadsScreen(
                    entries = downloads,
                    onRefresh = { scope.launch { refreshDownloads() } },
                    onOpen = { openDownloadedFile(context, it) },
                    onShare = { shareDownloadedFile(context, it) },
                    onDelete = { pendingDelete = it }
                )
                else -> SettingsScreen(
                    checking = checking, updating = updating,
                    updateMessage = updateMessage, release = release, pendingApk = pendingApk,
                    onCheck = { checkForUpdate(showResult = true) },
                    onInstall = {
                        val apk = pendingApk
                        if (apk != null && apk.exists()) {
                            if (ReleaseUpdater.canRequestInstall(context)) {
                                runCatching { ReleaseUpdater.install(context, apk) }
                                    .onFailure {
                                        scope.launch { snackbar.showSnackbar(it.message ?: "باز کردن نصب‌کننده ناموفق بود") }
                                    }
                            } else {
                                val intent = Intent(
                                    android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:${context.packageName}")
                                )
                                installSettingsLauncher.launch(intent)
                            }
                        }
                    },
                    onDownloadUpdate = {
                        release?.let { latest ->
                            scope.launch {
                                updating = true
                                updateMessage = "در حال دانلود و بررسی فایل آپدیت…"
                                runCatching { ReleaseUpdater.downloadAndVerify(context, latest) }
                                    .onSuccess { file ->
                                        pendingApk = file
                                        updateMessage = "فایل آپدیت دانلود و امضای آن تأیید شد."
                                    }
                                    .onFailure { error ->
                                        pendingApk = null
                                        updateMessage = error.message ?: "دانلود آپدیت ناموفق بود."
                                    }
                                updating = false
                            }
                        }
                    }
                )
            }
        }
    }

    pendingDelete?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("حذف دانلود؟") },
            text = { Text("«${entry.title}» از فهرست دانلودهای اندروید و حافظه حذف می‌شود.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) { DownloadRepository.remove(context, entry.id) }
                        refreshDownloads()
                    }
                    pendingDelete = null
                }) { Text("حذف", color = Danger) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("انصراف") } },
            containerColor = Panel, titleContentColor = TextMain, textContentColor = TextMuted
        )
    }
}

@Composable
private fun BrandHeader(subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(MintDim),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.Download, null, tint = Mint, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("MAXWORLD", color = TextMain, fontSize = 19.sp, fontWeight = FontWeight.Black, letterSpacing = 1.6.sp)
                Text("DOWNLOADER", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.8.sp)
            }
            Spacer(Modifier.weight(1f))
            Surface(color = PanelSoft, shape = CircleShape) {
                Text("MW", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(9.dp))
        Text(subtitle, color = TextMuted, fontSize = 12.sp)
    }
}

@Composable
private fun HomeScreen(
    url: String, onUrlChange: (String) -> Unit, activeCount: Int,
    completedCount: Int, onDownload: () -> Unit, onOpenBrowser: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BrandHeader("همهٔ دانلودها، یک‌جا. سریع، منظم و تحت کنترل تو.")
        Column(Modifier.padding(horizontal = 18.dp)) {
            Card(
                Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = PanelSoft)
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text("DOWNLOAD HUB", color = Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Spacer(Modifier.height(7.dp))
                    Text("لینک را وارد کن؛ دانلود را شروع کن.", color = TextMain, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value = url, onValueChange = onUrlChange, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("https://example.com/file.zip", color = TextMuted, fontSize = 12.sp) },
                        leadingIcon = { Icon(Icons.Rounded.Link, null, tint = Mint) },
                        singleLine = true, shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { onDownload() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Mint, unfocusedBorderColor = Color(0xFF31414B),
                            focusedTextColor = TextMain, unfocusedTextColor = TextMain, cursorColor = Mint
                        )
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onDownload, enabled = url.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Night)
                    ) {
                        Icon(Icons.Rounded.Download, null)
                        Spacer(Modifier.width(8.dp))
                        Text("شروع دانلود", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "لینک مستقیم فایل را وارد کن. دانلود محتوای رمزگذاری‌شده یا محافظت‌شده تضمین‌شدنی نیست.",
                        color = TextMuted, fontSize = 11.sp
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard("در حال دانلود", activeCount.toString(), Icons.Rounded.Speed, Modifier.weight(1f))
                StatCard("تکمیل‌شده", completedCount.toString(), Icons.Rounded.CheckCircle, Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
            Card(
                Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Panel)
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Language, null, tint = Mint, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("مرورگر داخلی", color = TextMain, fontWeight = FontWeight.SemiBold)
                        Text("وب‌گردی کن و لینک‌های دانلود مستقیم را به صف بفرست.", color = TextMuted, fontSize = 11.sp)
                    }
                    TextButton(onClick = onOpenBrowser) { Text("باز کردن", color = Mint) }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("ساخته‌شده برای MAXWORLD", color = TextMuted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StatCard(
    title: String, value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    Card(modifier, shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.padding(16.dp)) {
            Icon(icon, null, tint = Mint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(12.dp))
            Text(value, color = TextMain, fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Text(title, color = TextMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun BrowserScreen(onDownload: (String, String?, String?, String?, String?) -> Unit) {
    var address by rememberSaveable { mutableStateOf("https://www.google.com") }
    var currentUrl by rememberSaveable { mutableStateOf("https://www.google.com") }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var pageTitle by remember { mutableStateOf("مرورگر MAXWORLD") }

    BackHandler(enabled = canGoBack) { webView?.goBack() }

    Column(Modifier.fillMaxSize()) {
        BrandHeader("مرورگر داخلی")
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = address, onValueChange = { address = it }, modifier = Modifier.weight(1f),
                singleLine = true, placeholder = { Text("آدرس سایت") },
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { currentUrl = normalizeWebAddress(address) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Mint, unfocusedBorderColor = Color(0xFF31414B),
                    focusedTextColor = TextMain, unfocusedTextColor = TextMain, cursorColor = Mint
                )
            )
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(
                onClick = { currentUrl = normalizeWebAddress(address) },
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = MintDim, contentColor = Mint),
                contentPadding = PaddingValues(14.dp)
            ) { Icon(Icons.Rounded.OpenInNew, contentDescription = "باز کردن") }
        }
        Spacer(Modifier.height(8.dp))
        Text(pageTitle, color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(8.dp))
        AndroidView(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)),
            factory = { ctx ->
                WebView(ctx).apply {
                    webView = this
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.loadsImagesAutomatically = true
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView, url: String) {
                            address = url
                            pageTitle = view.title ?: url
                            canGoBack = view.canGoBack()
                        }
                    }
                    webChromeClient = WebChromeClient()
                    setDownloadListener(DownloadListener { url, userAgent, disposition, mimeType, _ ->
                        val fileName = android.webkit.URLUtil.guessFileName(url, disposition, mimeType)
                        val cookie = CookieManager.getInstance().getCookie(url)
                        onDownload(url, fileName, userAgent, cookie, mimeType)
                    })
                    loadUrl(currentUrl)
                }
            },
            update = { view ->
                if (view.tag != currentUrl) {
                    view.tag = currentUrl
                    view.loadUrl(currentUrl)
                }
            }
        )
    }
}

private fun normalizeWebAddress(value: String): String {
    val trimmed = value.trim()
    if (trimmed.isBlank()) return "https://www.google.com"
    return if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) trimmed
    else "https://$trimmed"
}

@Composable
private fun DownloadsScreen(
    entries: List<DownloadEntry>, onRefresh: () -> Unit,
    onOpen: (DownloadEntry) -> Unit, onShare: (DownloadEntry) -> Unit,
    onDelete: (DownloadEntry) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        BrandHeader("مدیریت فایل‌ها و دانلودهای دستگاه")
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.End) {
            OutlinedButton(
                onClick = onRefresh, shape = CircleShape, contentPadding = PaddingValues(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Mint)
            ) { Icon(Icons.Rounded.Refresh, contentDescription = "به‌روزرسانی فهرست") }
        }
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Folder, null, tint = Mint, modifier = Modifier.size(52.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("هنوز دانلودی ثبت نشده", color = TextMain, fontWeight = FontWeight.SemiBold)
                    Text("دانلودهایت اینجا نمایش داده می‌شوند.", color = TextMuted, fontSize = 12.sp)
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(entries, key = { it.id }) { entry ->
                    DownloadCard(entry, { onOpen(entry) }, { onShare(entry) }, { onDelete(entry) })
                }
            }
        }
    }
}

@Composable
private fun DownloadCard(
    entry: DownloadEntry, onOpen: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit
) {
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(MintDim),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (entry.isComplete) Icons.Rounded.CheckCircle else Icons.Rounded.Download, null, tint = Mint)
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.title, color = TextMain, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(statusText(entry), color = if (entry.status == android.app.DownloadManager.STATUS_FAILED) Danger else TextMuted, fontSize = 11.sp)
                }
                Text(
                    if (entry.isComplete) "100%" else if (entry.totalBytes > 0) "${entry.progress}%" else "…",
                    color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { if (entry.isComplete) 1f else entry.progress / 100f },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = Mint, trackColor = Color(0xFF2A3942)
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${formatBytes(entry.downloadedBytes)} / ${if (entry.totalBytes > 0) formatBytes(entry.totalBytes) else "نامشخص"}",
                    color = TextMuted, fontSize = 10.sp, modifier = Modifier.weight(1f)
                )
                if (entry.isComplete) {
                    TextButton(onClick = onOpen) {
                        Icon(Icons.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp)); Text("بازکردن")
                    }
                    TextButton(onClick = onShare) { Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp)) }
                }
                TextButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, null, tint = Danger, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

private fun statusText(entry: DownloadEntry): String = when (entry.status) {
    android.app.DownloadManager.STATUS_PENDING -> "در صف دانلود"
    android.app.DownloadManager.STATUS_RUNNING -> "در حال دانلود"
    android.app.DownloadManager.STATUS_PAUSED -> "موقتاً متوقف شده"
    android.app.DownloadManager.STATUS_SUCCESSFUL -> "دانلود تکمیل شد"
    android.app.DownloadManager.STATUS_FAILED -> "دانلود ناموفق · کد ${entry.reason}"
    else -> "وضعیت نامشخص"
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB".format(mb)
    return "%.2f GB".format(mb / 1024.0)
}

@Composable
private fun SettingsScreen(
    checking: Boolean, updating: Boolean, updateMessage: String,
    release: ReleaseInfo?, pendingApk: File?, onCheck: () -> Unit,
    onInstall: () -> Unit, onDownloadUpdate: () -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        BrandHeader("کنترل نسخه، امنیت و تنظیمات برنامه")
        Column(Modifier.padding(horizontal = 16.dp)) {
            Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SystemUpdateAlt, null, tint = Mint, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("به‌روزرسانی MAXWORLD", color = TextMain, fontWeight = FontWeight.Bold)
                            Text("نسخهٔ نصب‌شده: ${BuildConfig.VERSION_NAME}", color = TextMuted, fontSize = 11.sp)
                        }
                        if (checking) CircularProgressIndicator(Modifier.size(22.dp), color = Mint, strokeWidth = 2.dp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(updateMessage, color = TextMuted, fontSize = 12.sp)
                    if (release != null) {
                        Spacer(Modifier.height(12.dp))
                        Text(release.releaseName, color = Mint, fontWeight = FontWeight.Bold)
                        Text(release.notes.take(1200), color = TextMuted, fontSize = 11.sp, lineHeight = 17.sp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onCheck, enabled = !checking && !updating,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Mint)
                        ) {
                            Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(6.dp)); Text("بررسی نسخه")
                        }
                        if (release != null && pendingApk == null) {
                            Button(
                                onClick = onDownloadUpdate, enabled = !updating,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Night)
                            ) {
                                if (updating) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Night)
                                else Icon(Icons.Rounded.Download, null)
                                Spacer(Modifier.width(6.dp)); Text("دریافت آپدیت")
                            }
                        }
                        if (pendingApk != null) {
                            Button(
                                onClick = onInstall, modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Night)
                            ) {
                                Icon(Icons.Rounded.SystemUpdateAlt, null); Spacer(Modifier.width(6.dp)); Text("نصب نسخهٔ جدید")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            InfoCard(Icons.Rounded.Security, "امنیت آپدیت", "فایل آپدیت فقط پس از بررسی SHA-256 (در صورت انتشار digest)، نام بسته و تطبیق گواهی امضای APK با برنامهٔ نصب‌شده برای نصب آماده می‌شود.")
            Spacer(Modifier.height(10.dp))
            InfoCard(Icons.Rounded.Folder, "محل ذخیره", "فایل‌های دانلودی در پوشهٔ Download/MaxWorldDownloader ذخیره می‌شوند و از بخش دانلودها قابل مشاهده، بازکردن، اشتراک‌گذاری و حذف هستند.")
            Spacer(Modifier.height(10.dp))
            InfoCard(Icons.Rounded.Speed, "موتور دانلود", "دانلودهای مستقیم با Download Manager خود اندروید انجام می‌شوند تا اعلان‌ها، ادامهٔ دانلود پس از بسته‌شدن برنامه و مدیریت شبکه در اختیار سیستم باشد.")
            Spacer(Modifier.height(20.dp))
            Text("MAXWORLD DOWNLOADER  •  ${BuildConfig.VERSION_NAME}", color = TextMuted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun InfoCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Row(Modifier.padding(15.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, null, tint = Mint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Text(body, color = TextMuted, fontSize = 11.sp, lineHeight = 16.sp)
            }
        }
    }
}

private fun openDownloadedFile(context: Context, entry: DownloadEntry) {
    val uri = DownloadRepository.contentUri(context, entry.id) ?: return
    val mimeType = entry.mimeType ?: "*/*"
    if (mimeType.startsWith("video/") || mimeType.startsWith("audio/")) {
        val preview = Intent(context, MediaPreviewActivity::class.java).apply {
            data = uri
            putExtra(MediaPreviewActivity.EXTRA_TITLE, entry.title)
            putExtra(MediaPreviewActivity.EXTRA_MIME_TYPE, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { context.startActivity(preview) }
            .onFailure { Toast.makeText(context, it.message ?: "پخش رسانه ممکن نشد.", Toast.LENGTH_SHORT).show() }
        return
    }

    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "باز کردن فایل با…")) }
        .onFailure { Toast.makeText(context, "برنامه‌ای برای بازکردن این فایل پیدا نشد.", Toast.LENGTH_SHORT).show() }
}

private fun shareDownloadedFile(context: Context, entry: DownloadEntry) {
    val uri = DownloadRepository.contentUri(context, entry.id) ?: return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = entry.mimeType ?: "application/octet-stream"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری فایل")) }
        .onFailure { Toast.makeText(context, "اشتراک‌گذاری فایل ممکن نشد.", Toast.LENGTH_SHORT).show() }
}
