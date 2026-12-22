// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.screen

import android.app.Activity
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.soriful.inaya.accessibility.InayaAccessibilityService
import com.soriful.inaya.automation.AutomationLog
import com.soriful.inaya.automation.AutomationNotifications
import com.soriful.inaya.automation.AutomationPrefs
import com.soriful.inaya.debug.FailureTimeline
import com.soriful.inaya.power.ThermalGovernor
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Observable capture state so the UI can show active / idle. */
object ScreenCaptureState {
    val active = MutableStateFlow(false)
}

/**
 * Foreground screen capture service. Capture only runs after the user gives
 * explicit MediaProjection consent. While active it shows a persistent
 * notification with a Stop action and, when overlay permission is granted, a
 * floating indicator that stops capture when tapped.
 */
class ScreenCaptureService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var overlayView: TextView? = null
    private var lastCaptureAt = 0L
    private var width = 720
    private var height = 1280

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            AutomationLog.log(this@ScreenCaptureService, "Screen capture stopped by system")
            stopSelf()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AutomationNotifications.ensureChannels(this)
        when (intent?.action) {
            ACTION_STOP -> {
                AutomationLog.log(this, "Screen capture stopped by user")
                cleanup()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CAPTURE -> {
                startInForeground()
                captureFrame()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                startInForeground()
                if (projection == null) {
                    val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                    val data = IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent::class.java)
                    if (resultCode == Activity.RESULT_OK && data != null) {
                        startProjection(resultCode, data)
                    } else {
                        AutomationLog.log(this, "Screen capture not started: consent was not granted")
                        stopSelf()
                    }
                }
                return START_NOT_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    private fun startInForeground() {
        val notif = AutomationNotifications.screenNotification(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                AutomationNotifications.ID_SCREEN,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(AutomationNotifications.ID_SCREEN, notif)
        }
    }

    private fun startProjection(resultCode: Int, data: Intent) {
        try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = mpm.getMediaProjection(resultCode, data)
                ?: throw IllegalStateException("MediaProjection was not created")
            mp.registerCallback(projectionCallback, handler)
            projection = mp

            val metrics = screenMetrics()
            width = metrics.first
            height = metrics.second
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            virtualDisplay = mp.createVirtualDisplay(
                "InayaScreenCapture",
                width,
                height,
                resources.displayMetrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )
            ScreenCaptureState.active.value = true
            AutomationLog.log(this, "Screen capture active (${width}x${height}). Tap the floating indicator or Stop to end.")
            showOverlay()
        } catch (t: Throwable) {
            AutomationLog.log(this, "Screen capture failed: ${t.message ?: t.javaClass.simpleName}")
            cleanup()
            stopSelf()
        }
    }

    private fun screenMetrics(): Pair<Int, Int> {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            b.width().coerceAtLeast(1) to b.height().coerceAtLeast(1)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels.coerceAtLeast(1) to dm.heightPixels.coerceAtLeast(1)
        }
    }

    private fun captureFrame() {
        val reader = imageReader
        if (reader == null || projection == null) {
            AutomationLog.log(this, "Capture failed: screen capture is not active")
            return
        }
        val governor = ThermalGovernor.state.value
        val requestedAt = System.currentTimeMillis()
        if (governor.throttled && lastCaptureAt > 0L && requestedAt - lastCaptureAt < governor.captureCooldownMs) {
            val msg = "Capture throttled by thermal governor (cooldown ${governor.captureCooldownMs / 1000}s)"
            AutomationLog.log(this, msg)
            return
        }
        lastCaptureAt = requestedAt
        val image = runCatching { reader.acquireLatestImage() }.getOrNull()
        if (image == null) {
            AutomationLog.log(this, "Capture failed: no frame ready yet. Try again.")
            return
        }
        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * width
            val raw = Bitmap.createBitmap(width + rowPadding / pixelStride, height, Bitmap.Config.ARGB_8888)
            raw.copyPixelsFromBuffer(buffer)
            val cropped = Bitmap.createBitmap(raw, 0, 0, width, height)
            val dir = File(cacheDir, "screen_captures").apply { mkdirs() }
            val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
            val jpegQuality = if (governor.throttled) 55 else 72
            file.outputStream().use { out -> cropped.compress(Bitmap.CompressFormat.JPEG, jpegQuality, out) }
            raw.recycle()
            cropped.recycle()
            val screenText = InayaAccessibilityService.instance?.readScreenText().orEmpty()
            val now = System.currentTimeMillis()
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(now))
            AutomationPrefs.get(this).edit()
                .putString(AutomationPrefs.KEY_LAST_CAPTURE_PATH, file.absolutePath)
                .putLong(AutomationPrefs.KEY_LAST_CAPTURE_AT, now)
                .putString(AutomationPrefs.KEY_LAST_CAPTURE_TEXT, screenText)
                .putString(AutomationPrefs.KEY_LAST_CAPTURE, "$stamp · ${width}x${height} · ${file.length() / 1024} KB")
                .apply()
            AutomationLog.log(
                this,
                "Screen captured at $stamp (${width}x${height})" +
                    if (screenText.isBlank()) "; no accessibility text (service off or screen has no text)" else "; text: ${screenText.take(160)}"
            )
        } catch (t: Throwable) {
            AutomationLog.log(this, "Capture failed: ${t.message ?: t.javaClass.simpleName}")
            FailureTimeline.record("Capture", "Capture failed", t.message ?: t.javaClass.simpleName)
        } finally {
            runCatching { image.close() }
        }
    }

    private fun showOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            AutomationLog.log(this, "Overlay permission not granted: using the notification stop control only")
            return
        }
        try {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val view = TextView(this).apply {
                text = "● Screen capture active · Tap to stop"
                textSize = 12f
                setTextColor(0xFFFFFFFF.toInt())
                setBackgroundColor(0xCC1A1413.toInt())
                setPadding(22, 12, 22, 12)
                setOnClickListener {
                    AutomationLog.log(this@ScreenCaptureService, "Screen capture stopped from floating indicator")
                    stop(this@ScreenCaptureService)
                }
            }
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = 24
                y = 140
            }
            wm.addView(view, params)
            overlayView = view
        } catch (t: Throwable) {
            AutomationLog.log(this, "Floating indicator failed: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    private fun removeOverlay() {
        val view = overlayView ?: return
        overlayView = null
        runCatching {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.removeView(view)
        }
    }

    private fun cleanup() {
        removeOverlay()
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { projection?.unregisterCallback(projectionCallback) }
        runCatching { projection?.stop() }
        projection = null
        ScreenCaptureState.active.value = false
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.soriful.inaya.action.SCREEN_CAPTURE_START"
        const val ACTION_STOP = "com.soriful.inaya.action.SCREEN_CAPTURE_STOP"
        const val ACTION_CAPTURE = "com.soriful.inaya.action.SCREEN_CAPTURE_NOW"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { AutomationLog.log(context, "Could not start screen capture: ${it.message}") }
        }

        fun capture(context: Context) {
            val intent = Intent(context, ScreenCaptureService::class.java).setAction(ACTION_CAPTURE)
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { AutomationLog.log(context, "Capture request failed: ${it.message}") }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenCaptureService::class.java).setAction(ACTION_STOP)
            runCatching { context.startService(intent) }
            ScreenCaptureState.active.value = false
        }

        fun lastCaptureSummary(context: Context): String =
            runCatching { AutomationPrefs.get(context).getString(AutomationPrefs.KEY_LAST_CAPTURE, null) }.getOrNull()
                ?: "No capture yet"
    }
}
