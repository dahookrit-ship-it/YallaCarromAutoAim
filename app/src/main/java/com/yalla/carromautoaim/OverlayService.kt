
package com.yalla.carromautoaim

import android.app.*
import android.content.*
import android.graphics.*
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import android.widget.*
import kotlin.math.min

class OverlayService : Service() {

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var overlay: AimOverlay? = null
    private var windowManager: WindowManager? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        createNotification()

        val code = intent?.getIntExtra("resultCode", 0) ?: 0
        val data = intent?.getParcelableExtra<Intent>("resultData")

        if (code == 0 || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            val manager = getSystemService(
                MEDIA_PROJECTION_SERVICE
            ) as MediaProjectionManager

            projection = manager.getMediaProjection(code, data)

            val metrics = resources.displayMetrics
            val width = metrics.widthPixels
            val height = metrics.heightPixels
            val density = metrics.densityDpi

            reader = ImageReader.newInstance(
                width, height, PixelFormat.RGBA_8888, 2
            )

            display = projection?.createVirtualDisplay(
                "YallaCarromCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader?.surface,
                null,
                null
            )

            showOverlay()
        } catch (e: Exception) {
            android.util.Log.e("CarromAim", "Capture failed", e)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun createNotification() {
        val channelId = "carrom_aim_channel"

        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(
                channelId,
                "Carrom Auto Aim",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }

        val notification = Notification.Builder(this, channelId)
            .setContentTitle("Yalla Carrom Auto Aim")
            .setContentText("Screen analysis service is running")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()

        startForeground(1, notification)
    }

    private fun showOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        overlay = AimOverlay(this)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        windowManager?.addView(overlay, params)
    }

    override fun onDestroy() {
        try {
            display?.release()
            reader?.close()
            projection?.stop()
            overlay?.let { windowManager?.removeView(it) }
        } catch (e: Exception) {
            android.util.Log.e("CarromAim", "Cleanup failed", e)
        }

        super.onDestroy()
    }
}

class AimOverlay(context: Context) : View(context) {

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GREEN
        strokeWidth = 5f
        style = Paint.Style.STROKE
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GREEN
        textSize = 30f
        typeface = Typeface.DEFAULT_BOLD
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // Temporary overlay test line.
        // Real automatic detection will be added in VisionEngine.
        val w = width.toFloat()
        val h = height.toFloat()

        canvas.drawText("CARROM AUTO AIM", 25f, 45f, textPaint)
        canvas.drawLine(
            w * 0.5f, h * 0.8f,
            w * 0.5f, h * 0.4f,
            linePaint
        )
    }
}
