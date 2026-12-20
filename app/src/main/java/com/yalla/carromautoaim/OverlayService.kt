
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
            kotlin.math.hypot(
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
            25f, 45f, textPaint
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
                25f, 85f, textPaint
            )
        }
    }
}
