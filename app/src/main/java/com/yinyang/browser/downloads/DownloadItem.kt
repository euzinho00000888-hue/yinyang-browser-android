package com.yinyang.browser.downloads

import java.net.HttpURLConnection

enum class DownloadState { QUEUED, RUNNING, PAUSED, DONE, FAILED }

class DownloadItem(
    val id: Long,
    val url: String,
    var fileName: String,
    var mime: String?,
    val userAgent: String?,
    val isPrivate: Boolean
) {
    @Volatile var state: DownloadState = DownloadState.QUEUED
    @Volatile var downloaded: Long = 0
    @Volatile var total: Long = -1
    @Volatile var error: String? = null
    @Volatile var validator: String? = null   // ETag ou Last-Modified, para retomar com segurança
    @Volatile var speed: Long = 0             // bytes por segundo (aproximado)
    @Volatile var connection: HttpURLConnection? = null
    @Volatile var generation: Int = 0         // cada início/retomada cria uma nova geração

    val percent: Int get() = if (total > 0) ((downloaded * 100) / total).toInt().coerceIn(0, 100) else -1
    val active: Boolean get() = state == DownloadState.RUNNING || state == DownloadState.QUEUED
}
