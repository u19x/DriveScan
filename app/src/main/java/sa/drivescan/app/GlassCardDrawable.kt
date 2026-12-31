package sa.drivescan.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

class GlassCardDrawable(
    private val cornerRadiusPx: Float,
    private val density: Float,
    private val accentColor: Int = Color.parseColor("#38BDF8"),
    private val highlighted: Boolean = false,
    private val lightTheme: Boolean = false
) : Drawable() {

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }
    private val topRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
    }
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return

        val inset = 1.2f * density
        rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)

        val topColor = when {
            lightTheme && highlighted -> Color.argb(245, 236, 246, 255)
            lightTheme -> Color.argb(242, 255, 255, 255)
            highlighted -> Color.argb(235, 22, 36, 56)
            else -> Color.argb(230, 19, 28, 43)
        }
        val botColor = when {
            lightTheme && highlighted -> Color.argb(248, 224, 240, 254)
            lightTheme -> Color.argb(245, 241, 245, 249)
            highlighted -> Color.argb(245, 13, 22, 36)
            else -> Color.argb(240, 12, 18, 29)
        }

        bodyPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(topColor, botColor),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, bodyPaint)

        borderPaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(
                if (highlighted) accentColor else Color.argb(95, 148, 163, 184),
                Color.argb(45, 56, 189, 248),
                Color.argb(35, 148, 163, 184)
            ),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, borderPaint)

        topRimPaint.color = if (highlighted) {
            Color.argb(170, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
        } else {
            Color.argb(75, 255, 255, 255)
        }
        canvas.drawLine(
            rect.left + cornerRadiusPx,
            rect.top + 0.6f * density,
            rect.right - cornerRadiusPx,
            rect.top + 0.6f * density,
            topRimPaint
        )
    }

    override fun setAlpha(alpha: Int) {
        bodyPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        bodyPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
