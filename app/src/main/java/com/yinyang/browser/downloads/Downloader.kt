package com.yinyang.browser.downloads

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.webkit.CookieManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Gerenciador de downloads próprio: baixa para a pasta do app, com pausa, retomada (Range),
 * serviço em primeiro plano e lista persistida. Downloads de abas Yang não ficam registrados no disco.
 */
object Downloader {
    private lateinit var appContext: Context
    private val items = ArrayList<DownloadItem>()
    private val jobs = HashMap<Long, Job>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    val listeners = CopyOnWriteArrayList<() -> Unit>()
    private var lastNotify = 0L

    fun init(context: Context) {
        appContext = context.applicationContext
        load()
    }

    val dir: File
        get() = (appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: File(appContext.filesDir, "downloads"))
            .apply { mkdirs() }

    private val store: File get() = File(appContext.filesDir, "downloads.json")

    @Synchronized fun all(): List<DownloadItem> = items.toList().sortedByDescending { it.id }
    @Synchronized fun find(id: Long) = items.firstOrNull { it.id == id }
    @Synchronized fun activeCount() = items.count { it.state == DownloadState.RUNNING || it.state == DownloadState.QUEUED }
    fun fileOf(item: DownloadItem) = File(dir, item.fileName)

    // ---------- Ações ----------
    fun enqueue(url: String, fileName: String, mime: String?, userAgent: String?, isPrivate: Boolean): DownloadItem {
        val item = DownloadItem(System.currentTimeMillis(), url, uniqueName(sanitize(fileName)), mime, userAgent, isPrivate)
        synchronized(this) { items.add(item) }
        start(item)
        return item
    }

    fun resume(id: Long) {
        val item = find(id) ?: return
        if (item.state == DownloadState.PAUSED || item.state == DownloadState.FAILED) {
            item.error = null
            start(item)
        }
    }

    fun pause(id: Long) {
        val item = find(id) ?: return
        if (!item.active) return
        item.state = DownloadState.PAUSED
        jobs[id]?.cancel()
        try { item.connection?.disconnect() } catch (_: Exception) { }
        changed(true)
    }

    fun remove(id: Long, deleteFile: Boolean) {
        val item = find(id) ?: return
        item.state = DownloadState.PAUSED
        jobs[id]?.cancel()
        try { item.connection?.disconnect() } catch (_: Exception) { }
        if (deleteFile) fileOf(item).delete()
        synchronized(this) { items.remove(item) }
        changed(true)
    }

    fun clearFinished() {
        all().filter { it.state == DownloadState.DONE }.forEach { remove(it.id, false) }
    }

    // ---------- Execução ----------
    private fun start(item: DownloadItem) {
        item.state = DownloadState.QUEUED
        val gen = ++item.generation
        val old = jobs[item.id]
        old?.cancel()
        jobs[item.id] = scope.launch {
            old?.join() // espera a execução anterior terminar antes de continuar o mesmo arquivo
            run(item, gen)
        }
        DownloadService.sync(appContext)
        changed(true)
    }

    private suspend fun run(item: DownloadItem, gen: Int) {
        if (item.generation != gen || item.state != DownloadState.QUEUED) return
        item.state = DownloadState.RUNNING
        changed(true)
        val file = fileOf(item)
        try {
            if (!file.exists()) { item.downloaded = 0; item.validator = null } else item.downloaded = file.length()
            var conn = open(item.url, item, item.downloaded)
            item.connection = conn
            var code = conn.responseCode
            if (code == 416 && item.downloaded > 0) { // já estava completo
                item.total = item.downloaded
                finish(item); return
            }
            if (code !in 200..299) throw IllegalStateException("Servidor respondeu $code")
            val append: Boolean
            if (code == 206 && item.downloaded > 0) {
                append = true
                val range = conn.getHeaderField("Content-Range") // bytes a-b/total
                item.total = range?.substringAfter('/')?.toLongOrNull() ?: -1
            } else {
                append = false
                item.downloaded = 0
                item.total = conn.contentLengthLong
            }
            item.validator = conn.getHeaderField("ETag") ?: conn.getHeaderField("Last-Modified") ?: item.validator
            conn.getContentType()?.substringBefore(';')?.trim()?.takeIf { item.mime.isNullOrEmpty() }?.let { item.mime = it }

            conn.inputStream.use { input ->
                FileOutputStream(file, append).use { out ->
                    val buf = ByteArray(32 * 1024)
                    var windowStart = System.currentTimeMillis()
                    var windowBytes = 0L
                    while (item.generation == gen && item.state == DownloadState.RUNNING) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        item.downloaded += n
                        windowBytes += n
                        val now = System.currentTimeMillis()
                        if (now - windowStart >= 800) {
                            item.speed = windowBytes * 1000 / (now - windowStart)
                            windowStart = now; windowBytes = 0
                            changed(false)
                        }
                    }
                }
            }
            if (item.generation == gen && item.state == DownloadState.RUNNING) {
                if (item.total > 0 && item.downloaded < item.total) throw IllegalStateException("Conexão interrompida")
                finish(item)
            }
        } catch (e: Exception) {
            if (item.generation == gen && (item.state == DownloadState.RUNNING || item.state == DownloadState.QUEUED)) {
                item.state = DownloadState.FAILED
                item.error = e.message ?: "Falha no download"
            }
        } finally {
            if (item.generation == gen) {
                item.speed = 0
                try { item.connection?.disconnect() } catch (_: Exception) { }
                item.connection = null
            }
            changed(true)
        }
    }

    private fun finish(item: DownloadItem) {
        item.state = DownloadState.DONE
        item.speed = 0
    }

    private fun open(startUrl: String, item: DownloadItem, from: Long): HttpURLConnection {
        var url = startUrl
        var redirects = 0
        while (true) {
            require(url.startsWith("http://") || url.startsWith("https://")) { "Endereço não suportado" }
            val c = URL(url).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            item.userAgent?.let { c.setRequestProperty("User-Agent", it) }
            if (!item.isPrivate) CookieManager.getInstance().getCookie(url)?.let { c.setRequestProperty("Cookie", it) }
            if (from > 0) {
                c.setRequestProperty("Range", "bytes=$from-")
                item.validator?.let { c.setRequestProperty("If-Range", it) }
            }
            val code = c.responseCode
            if (code in intArrayOf(301, 302, 303, 307, 308)) {
                val loc = c.getHeaderField("Location") ?: throw IllegalStateException("Redirecionamento inválido")
                c.disconnect()
                url = URL(URL(url), loc).toString()
                if (++redirects > 6) throw IllegalStateException("Redirecionamentos demais")
                continue
            }
            return c
        }
    }

    // ---------- Notificação de progresso ----------
    private fun changed(force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastNotify < 400) return
        lastNotify = now
        if (!force) { fire(); return }
        persist()
        DownloadService.sync(appContext)
        fire()
    }

    private fun fire() { main.post { listeners.forEach { it() } } }

    // ---------- Arquivos ----------
    private fun sanitize(name: String): String {
        val clean = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().trim('.').take(120)
        return clean.ifEmpty { "arquivo" }
    }

    private fun uniqueName(name: String): String {
        val used = items.map { it.fileName }.toSet()
        if (name !in used && !File(dir, name).exists()) return name
        val base = name.substringBeforeLast('.', name)
        val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
        var i = 1
        while (true) {
            val candidate = "$base ($i)$ext"
            if (candidate !in used && !File(dir, candidate).exists()) return candidate
            i++
        }
    }

    fun uriFor(context: Context, item: DownloadItem): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".files", fileOf(item))

    fun openIntent(context: Context, item: DownloadItem): Intent =
        Intent(Intent.ACTION_VIEW).setDataAndType(uriFor(context, item), item.mime?.takeIf { it.isNotEmpty() } ?: "*/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    fun shareIntent(context: Context, item: DownloadItem): Intent =
        Intent(Intent.ACTION_SEND).setType(item.mime?.takeIf { it.isNotEmpty() } ?: "*/*")
            .putExtra(Intent.EXTRA_STREAM, uriFor(context, item)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    /** Copia para a pasta pública Downloads. No Android 9 ou anterior precisa da permissão de armazenamento. */
    fun saveToPublic(context: Context, item: DownloadItem): Boolean {
        val src = fileOf(item)
        if (!src.exists()) return false
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, item.fileName)
                    item.mime?.takeIf { it.isNotEmpty() }?.let { put(MediaStore.Downloads.MIME_TYPE, it) }
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
                context.contentResolver.openOutputStream(uri)!!.use { out -> src.inputStream().use { it.copyTo(out) } }
            } else {
                val target = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), item.fileName)
                target.parentFile?.mkdirs()
                src.copyTo(target, overwrite = false)
            }
            true
        } catch (_: Exception) { false }
    }

    // ---------- Persistência ----------
    private fun persist() {
        val arr = JSONArray()
        synchronized(this) {
            items.filter { !it.isPrivate }.forEach {
                arr.put(JSONObject().put("id", it.id).put("url", it.url).put("name", it.fileName)
                    .put("mime", it.mime ?: "").put("ua", it.userAgent ?: "").put("state", it.state.name)
                    .put("done", it.downloaded).put("total", it.total).put("val", it.validator ?: "")
                    .put("err", it.error ?: ""))
            }
        }
        try { store.writeText(arr.toString()) } catch (_: Exception) { }
    }

    private fun load() {
        try {
            if (!store.exists()) return
            val arr = JSONArray(store.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val item = DownloadItem(o.getLong("id"), o.getString("url"), o.getString("name"),
                    o.optString("mime").ifEmpty { null }, o.optString("ua").ifEmpty { null }, false)
                val saved = runCatching { DownloadState.valueOf(o.getString("state")) }.getOrDefault(DownloadState.PAUSED)
                // O que estava baixando quando o app fechou vira "pausado" e pode ser retomado.
                item.state = if (saved == DownloadState.RUNNING || saved == DownloadState.QUEUED) DownloadState.PAUSED else saved
                item.downloaded = fileOf(item).takeIf { it.exists() }?.length() ?: o.optLong("done")
                item.total = o.optLong("total", -1)
                item.validator = o.optString("val").ifEmpty { null }
                item.error = o.optString("err").ifEmpty { null }
                if (item.state == DownloadState.DONE && !fileOf(item).exists()) continue
                items.add(item)
            }
        } catch (_: Exception) { }
    }
}
