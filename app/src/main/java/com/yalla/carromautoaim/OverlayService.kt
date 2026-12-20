
package com.yalla.carromautoaim

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import kotlin.math.max

class OverlayService : Service() {

    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var overlay: AimOverlay? = null
    private var windowManager: WindowManager? = null

    private var workerThread: HandlerThread? = null
    private var worker: Handler? = null

    @Volatile
    private var processing = false

    private var lastFrameTime = 0L

    private val projectionCallback =
        object : MediaProjection.Callback() {
            override fun onStop() {
                stopSelf()
            }
        }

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

            workerThread = HandlerThread("CarromVision")
            workerThread?.start()
            worker = Handler(workerThread!!.looper)

            showOverlay()

            projection?.registerCallback(
                projectionCallback,
                worker
            )

            reader = ImageReader.newInstance(
                width,
                height,
                PixelFormat.RGBA_8888,
                3
            )

            reader?.setOnImageAvailableListener(
                { source ->
                    processFrame(source)
                },
                worker
            )

            display = projection?.createVirtualDisplay(
                "YallaCarromCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader?.surface,
                null,
                worker
            )

        } catch (e: Exception) {
            android.util.Log.e(
                "CarromAim",
                "Capture startup failed",
                e
            )
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun processFrame(source: ImageReader) {

        val image: Image = try {
            source.acquireLatestImage() ?: return
        } catch (e: Exception) {
            android.util.Log.e("CarromAim", "Image acquire failed", e)
            return
        }

        if (processing) {
            image.close()
            return
        }

        val now = SystemClock.elapsedRealtime()

        if (now - lastFrameTime < 350L) {
            image.close()
            return
        }

        processing = true
        lastFrameTime = now

        var bitmap: Bitmap? = null

        try {
            val plane = image.planes[0]
            val buffer = plane.buffer

            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride

            val width = image.width
            val height = image.height

            val paddedWidth = max(
                width,
                rowStride / pixelStride
            )

            val padded = Bitmap.createBitmap(
                paddedWidth,
                height,
                Bitmap.Config.ARGB_8888
            )

            buffer.rewind()
            padded.copyPixelsFromBuffer(buffer)

            bitmap = Bitmap.createBitmap(
                padded,
                0,
                0,
                width,
                height
            )

            if (bitmap !== padded) {
                padded.recycle()
            }

        } catch (e: Exception) {
            android.util.Log.e(
                "CarromAim",
                "Frame conversion failed",
                e
            )
        } finally {
            image.close()
        }

        try {
            val frame = bitmap

            if (frame != null && !frame.isRecycled) {

                val result = VisionEngine.detect(frame)

                val segments = PhysicsEngine.calculate(result)

                overlay?.post {
                    overlay?.updateSegments(segments)
                }

                frame.recycle()
            }

        } catch (e: Exception) {
            android.util.Log.e(
                "CarromAim",
                "Vision processing failed",
                e
            )
        } finally {
            processing = false
        }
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

        val notification = Notification.Builder(
            this,
            channelId
        )
            .setContentTitle("Yalla Carrom Auto Aim")
            .setContentText("Automatic screen analysis active")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                1,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(1, notification)
        }
    }

    private fun showOverlay() {

        windowManager = getSystemService(
            WINDOW_SERVICE
        ) as WindowManager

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
            reader?.setOnImageAvailableListener(null, null)

            projection?.unregisterCallback(projectionCallback)

            display?.release()
            reader?.close()

            projection?.stop()

            overlay?.let {
                windowManager?.removeView(it)
            }

            workerThread?.quitSafely()

        } catch (e: Exception) {
            android.util.Log.e(
                "CarromAim",
                "Cleanup failed",
                e
            )
        }

        super.onDestroy()
    }
}

class AimOverlay(context: Context) : View(context) {

    private val linePaint = Paint(
        Paint.ANTI_ALIAS_FLAG
    ).apply {
        color = Color.GREEN
        strokeWidth = 5f
        style = Paint.Style.STROKE
    }

    private val textPaint = Paint(
        Paint.ANTI_ALIAS_FLAG
    ).apply {
        color = Color.GREEN
        textSize = 28f
        typeface = Typeface.DEFAULT_BOLD
    }

    @Volatile
    private var segments: List<AimSegment> = emptyList()

    fun updateSegments(value: List<AimSegment>) {
        segments = value
        invalidate()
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
                linePaint
            )
        }

        if (segments.isEmpty()) {
            canvas.drawText(
                "SEARCHING FOR COINS...",
                25f,
                85f,
                textPaint
            )
        }
    }
}
