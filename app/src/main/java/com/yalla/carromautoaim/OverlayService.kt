
package com.yalla.carromautoaim

import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.Paint
import android.graphics.Canvas
import android.graphics.Color
import android.util.Log
import kotlin.math.hypot

class OverlayService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var overlay: AimOverlay? = null
    private var windowManager: WindowManager? = null

    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null

    private var screenWidth = 0
    private var screenHeight = 0
    private var screenDensity = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent.getIntExtra("resultCode", 0)

        val resultData =
            if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(
                    "resultData",
                    Intent::class.java
                )
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra<Intent>("resultData")
            }

        if (resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundServiceNotification()

        try {
            val manager = getSystemService(
                Context.MEDIA_PROJECTION_SERVICE
            ) as MediaProjectionManager

            projection = manager.getMediaProjection(
                resultCode,
                resultData
            )

            if (projection == null) {
                stopSelf()
                return START_NOT_STICKY
            }

            setupScreen()
            showOverlay()
            startCapture()

        } catch (e: Exception) {
            Log.e("CARROM_AIM", "Start error", e)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun startForegroundServiceNotification() {

        val channelId = "carrom_aim_channel"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Carrom Auto Aim",
                NotificationManager.IMPORTANCE_LOW
            )

            val manager = getSystemService(
                NotificationManager::class.java
            )

            manager.createNotificationChannel(channel)
        }

        val notification = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, channelId)
                .setContentTitle("YALLA CARROM AUTO AIM")
                .setContentText("Screen analysis is running")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("YALLA CARROM AUTO AIM")
                .setContentText("Screen analysis is running")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .build()
        }

        startForeground(1001, notification)
    }

    private fun setupScreen() {

        val metrics = DisplayMetrics()

        @Suppress("DEPRECATION")
        val display = (getSystemService(
            Context.WINDOW_SERVICE
        ) as WindowManager).defaultDisplay

        @Suppress("DEPRECATION")
        display.getRealMetrics(metrics)

        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        screenDensity = metrics.densityDpi

        workerThread = HandlerThread("CarromCaptureThread")
        workerThread?.start()
        workerHandler = Handler(workerThread!!.looper)
    }

    private fun showOverlay() {

        windowManager = getSystemService(
            Context.WINDOW_SERVICE
        ) as WindowManager

        overlay = AimOverlay(this)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= 26)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        params.gravity = Gravity.TOP or Gravity.START

        windowManager?.addView(overlay, params)
    }

    private fun startCapture() {

        imageReader = ImageReader.newInstance(
            screenWidth,
            screenHeight,
            PixelFormat.RGBA_8888,
            2
        )

        imageReader?.setOnImageAvailableListener(
            { reader ->

                var image: Image? = null
                var bitmap: Bitmap? = null

                try {
                    image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener

                    bitmap = imageToBitmap(image)

                    if (bitmap != null) {
                        val result = VisionEngine.detect(bitmap)
                        val segments = PhysicsEngine.calculate(result)

                        overlay?.updateSegments(segments)
                    }

                } catch (e: Exception) {
                    Log.e("CARROM_AIM", "Frame error", e)
                } finally {
                    bitmap?.recycle()
                    image?.close()
                }

            },
            workerHandler
        )

        virtualDisplay = projection?.createVirtualDisplay(
            "CarromAutoAim",
            screenWidth,
            screenHeight,
            screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            workerHandler
        )
    }

    private fun imageToBitmap(image: Image): Bitmap {

        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride

        val rowPadding =
            rowStride - pixelStride * image.width

        val paddedWidth =
            image.width + rowPadding / pixelStride

        val paddedBitmap = Bitmap.createBitmap(
            paddedWidth,
            image.height,
            Bitmap.Config.ARGB_8888
        )

        buffer.rewind()
        paddedBitmap.copyPixelsFromBuffer(buffer)

        val result = Bitmap.createBitmap(
            paddedBitmap,
            0,
            0,
            image.width,
            image.height
        )

        paddedBitmap.recycle()

        return result
    }

    override fun onDestroy() {

        try {
            imageReader?.setOnImageAvailableListener(null, null)
            virtualDisplay?.release()
            imageReader?.close()
            projection?.stop()

            overlay?.let {
                windowManager?.removeView(it)
            }

            workerThread?.quitSafely()

        } catch (e: Exception) {
            Log.e("CARROM_AIM", "Stop error", e)
        }

        projection = null
        virtualDisplay = null
        imageReader = null
        overlay = null
        workerThread = null
        workerHandler = null

        super.onDestroy()
    }
}

class AimOverlay(context: Context) : View(context) {

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 255, 70)
        strokeWidth = 12f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
        setShadowLayer(9f, 0f, 0f, Color.GREEN)
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(100, 0, 255, 70)
        strokeWidth = 22f
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GREEN
        textSize = 28f
        typeface = Typeface.DEFAULT_BOLD
    }

    @Volatile
    private var segments: List<AimSegment> = emptyList()

    fun updateSegments(value: List<AimSegment>) {
        segments = value.filter {
            hypot(
                it.endX - it.startX,
                it.endY - it.startY
            ) > 40f
        }
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        canvas.drawText(
            "YALLA CARROM AUTO AIM",
            25f,
            45f,
            textPaint
        )

        for (segment in segments) {
            canvas.drawLine(
                segment.startX,
                segment.startY,
                segment.endX,
                segment.endY,
                glowPaint
            )

            canvas.drawLine(
                segment.startX,
                segment.startY,
                segment.endX,
                segment.endY,
                linePaint
            )
        }

        if (segments.isEmpty()) {
            canvas.drawText(
                "SEARCHING FOR TARGET...",
                25f,
                85f,
                textPaint
            )
        }
    }
}
