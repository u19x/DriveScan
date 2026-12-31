package sa.drivescan.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class ArcGaugeView(
    context: Context,
    private val titleText: String,
    private val unitText: String,
    private val maxValue: Float,
    private val accentColor: Int,
    private val lightTheme: Boolean = false
) : View(context) {

    private var currentValue: Float? = null
    private val density = resources.displayMetrics.density
    private val arcRect = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(55, 148, 163, 184)
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.argb(70, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = accentColor
    }

    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        color = Color.argb(95, 203, 213, 225)
    }

    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (lightTheme) Color.parseColor("#0F172A") else Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (lightTheme) Color.parseColor("#475569") else Color.parseColor("#94A3B8")
        textAlign = Paint.Align.CENTER
    }

    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (lightTheme) Color.parseColor("#1E293B") else Color.parseColor("#E2E8F0")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    fun setValue(value: Float?) {
        currentValue = value
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val size = min(w, h)
        val stroke = (size * 0.068f).coerceIn(7f * density, 16f * density)
        trackPaint.strokeWidth = stroke
        progressPaint.strokeWidth = stroke
        glowPaint.strokeWidth = stroke * 1.9f

        val radius = (size * 0.42f) - stroke
        val cx = w / 2f
        val cy = h * 0.50f
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)

        val startAngle = 135f
        val sweepTotal = 270f

        // Background track arc
        canvas.drawArc(arcRect, startAngle, sweepTotal, false, trackPaint)

        // Subtle inner tick marks
        val tickCount = 24
        val innerR = radius - stroke * 0.9f
        val outerR = radius - stroke * 1.55f
        for (i in 0..tickCount) {
            val angleDeg = startAngle + (sweepTotal * i / tickCount)
            val rad = Math.toRadians(angleDeg.toDouble())
            val x1 = cx + (innerR * cos(rad)).toFloat()
            val y1 = cy + (innerR * sin(rad)).toFloat()
            val x2 = cx + (outerR * cos(rad)).toFloat()
            val y2 = cy + (outerR * sin(rad)).toFloat()
            canvas.drawLine(x1, y1, x2, y2, tickPaint)
        }

        // Active glowing arc
        val valNum = currentValue
        if (valNum != null && maxValue > 0f) {
            val ratio = (valNum / maxValue).coerceIn(0f, 1f)
            val sweep = sweepTotal * ratio
            if (sweep > 1f) {
                canvas.drawArc(arcRect, startAngle, sweep, false, glowPaint)
                canvas.drawArc(arcRect, startAngle, sweep, false, progressPaint)
            }
        }

        // Center digital readout
        valuePaint.textSize = (size * 0.175f).coerceIn(18f * density, 40f * density)
        unitPaint.textSize = (size * 0.068f).coerceIn(10f * density, 16f * density)
        titlePaint.textSize = (size * 0.075f).coerceIn(11f * density, 17f * density)

        val displayStr = when {
            valNum == null -> "--"
            maxValue >= 1000f -> String.format("%,d", valNum.toInt())
            else -> valNum.toInt().toString()
        }
        canvas.drawText(displayStr, cx, cy + valuePaint.textSize * 0.22f, valuePaint)
        canvas.drawText(unitText, cx, cy + valuePaint.textSize * 0.22f + unitPaint.textSize * 1.45f, unitPaint)
        canvas.drawText(titleText, cx, cy + radius * 0.92f, titlePaint)
    }
}
