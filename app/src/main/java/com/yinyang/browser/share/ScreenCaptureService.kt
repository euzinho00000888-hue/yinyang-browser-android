package com.yinyang.browser.share

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.Display
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.yinyang.browser.R
import java.io.ByteArrayOutputStream

/** Captura a tela com MediaProjection e entrega quadros JPEG ao [ScreenShare]. */
class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var fps = 12
    private var lastFrame = 0L
    private var capW = 0
    private var capH = 0
    private var stopping = false

    private val callback = object : MediaProjection.Callback() {
        override fun onStop() { if (!stopping) ScreenShare.stop(true) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ScreenShare.stop(true)
            return START_NOT_STICKY
        }
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        val data = intent?.let { IntentCompat.getParcelableExtra(it, EXTRA_DATA, Intent::class.java) }
        if (intent == null || data == null || code == 0) {
            ScreenShare.stop(true)
            stopSelf()
            return START_NOT_STICKY
        }
        fps = intent.getIntExtra(EXTRA_FPS, 12).coerceIn(5, 20)
        createChannel(this)
        startInForeground()

        thread = HandlerThread("yy-screen").also { it.start() }
        handler = Handler(thread!!.looper)
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val p = try { mpm.getMediaProjection(code, data) } catch (_: Exception) { null }
        if (p == null) {
            ScreenShare.stop(true)
            stopSelf()
            return START_NOT_STICKY
        }
        projection = p
        p.registerCallback(callback, handler)
        try {
            startDisplay()
        } catch (_: Exception) {
            ScreenShare.stop(true)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startInForeground() {
        var type = 0
        if (Build.VERSION.SDK_INT >= 29) type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        val micGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        // Com o microfone já liberado ao site, manter o tipo "microfone" deixa a chamada viva em segundo plano.
        val withMic = if (Build.VERSION.SDK_INT >= 30 && micGranted) type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else type
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), withMic)
        } catch (_: SecurityException) {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
        }
    }

    private fun buildNotification(): Notification {
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        val open = PendingIntent.getActivity(this, 2, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_share)
            .setContentTitle(getString(R.string.share_notif_title))
            .setContentText(getString(R.string.share_notif_text))
            .setContentIntent(open)
            .addAction(0, getString(R.string.share_stop), stop)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun measure(): IntArray {
        val dm = DisplayMetrics()
        val dms = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        @Suppress("DEPRECATION")
        dms.getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(dm)
        val scale = minOf(1f, MAX_EDGE / maxOf(dm.widthPixels, dm.heightPixels).toFloat())
        val w = (dm.widthPixels * scale).toInt() and 1.inv()
        val h = (dm.heightPixels * scale).toInt() and 1.inv()
        return intArrayOf(maxOf(w, 2), maxOf(h, 2), dm.densityDpi)
    }

    private fun newReader(w: Int, h: Int): ImageReader {
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        r.setOnImageAvailableListener({ onImage(it) }, handler)
        return r
    }

    private fun startDisplay() {
        val m = measure()
        capW = m[0]; capH = m[1]
        val r = newReader(capW, capH)
        reader = r
        // No Android 14 só se pode criar a tela virtual uma vez por permissão; depois usamos resize().
        display = projection!!.createVirtualDisplay(
            "yinyang-screen", capW, capH, m[2],
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, handler
        )
        ScreenShare.sendInfo(capW, capH, fps)
    }

    private fun resizeDisplay() {
        val d = display ?: return
        val m = measure()
        if (m[0] == capW && m[1] == capH) return
        capW = m[0]; capH = m[1]
        val old = reader
        val r = newReader(capW, capH)
        reader = r
        d.resize(capW, capH, m[2])
        d.surface = r.surface
        old?.setOnImageAvailableListener(null, null)
        old?.close()
        ScreenShare.sendInfo(capW, capH, fps)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        handler?.postDelayed({ resizeDisplay() }, 300)
    }

    private fun onImage(r: ImageReader) {
        val image = try { r.acquireLatestImage() } catch (_: Exception) { null } ?: return
        try {
            val now = SystemClock.elapsedRealtime()
            if (now - lastFrame < 1000L / fps) return
            lastFrame = now
            val plane = image.planes[0]
            val pixelStride = plane.pixelStride
            val rowPadding = plane.rowStride - pixelStride * image.width
            val full = Bitmap.createBitmap(image.width + rowPadding / pixelStride, image.height, Bitmap.Config.ARGB_8888)
            full.copyPixelsFromBuffer(plane.buffer)
            val bmp = if (rowPadding > 0) {
                Bitmap.createBitmap(full, 0, 0, image.width, image.height).also { full.recycle() }
            } else full
            val out = ByteArrayOutputStream(96 * 1024)
            bmp.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            bmp.recycle()
            ScreenShare.sendFrame(out.toByteArray())
        } catch (_: Exception) {
        } finally {
            image.close()
        }
    }

    override fun onDestroy() {
        stopping = true
        try { projection?.unregisterCallback(callback) } catch (_: Exception) { }
        try { display?.release() } catch (_: Exception) { }
        try { reader?.setOnImageAvailableListener(null, null); reader?.close() } catch (_: Exception) { }
        try { projection?.stop() } catch (_: Exception) { }
        thread?.quitSafely()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val EXTRA_FPS = "fps"
        private const val ACTION_STOP = "com.yinyang.browser.SCREEN_STOP"
        private const val CHANNEL = "yy_screen_share"
        private const val NOTIFICATION_ID = 4202
        private const val MAX_EDGE = 1600f
        private const val JPEG_QUALITY = 65

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                val ch = NotificationChannel(CHANNEL, context.getString(R.string.share_channel), NotificationManager.IMPORTANCE_LOW)
                context.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
            }
        }
    }
}
