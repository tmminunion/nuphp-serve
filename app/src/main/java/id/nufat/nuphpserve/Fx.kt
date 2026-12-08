package id.nufat.nuphpserve

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

private fun density(ctx: Context): Float = ctx.resources.displayMetrics.density

abstract class FxDrawable : Drawable() {
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** Bentuk sudut terpotong (chamfer) + garis tepi gradien + glow neon. */
class ChamferDrawable(
    ctx: Context,
    cutDp: Float,
    private val allCorners: Boolean,
    private val strokeFrom: Int,
    private val strokeTo: Int,
    private val fillFrom: Int,
    private val fillTo: Int = fillFrom,
    private val glow: Int = 0,
    private val glowAlpha: Int = 60,
    strokeDp: Float = 1.2f
) : FxDrawable() {
    private val d = density(ctx)
    private val cut = cutDp * d
    private val strokeW = strokeDp * d
    private val inset = if (glow != 0) 3f * d else strokeW / 2f + 0.5f
    private val path = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }

    init {
        strokePaint.strokeWidth = strokeW
        fillPaint.color = fillFrom
    }

    override fun onBoundsChange(bounds: Rect) {
        val l = bounds.left + inset
        val t = bounds.top + inset
        val r = bounds.right - inset
        val b = bounds.bottom - inset
        if (r - l <= 0f || b - t <= 0f) {
            path.reset()
            return
        }
        val c = minOf(cut, (r - l) / 3f, (b - t) / 2f).coerceAtLeast(0f)
        path.reset()
        if (allCorners) {
            path.moveTo(l + c, t)
            path.lineTo(r - c, t)
            path.lineTo(r, t + c)
            path.lineTo(r, b - c)
            path.lineTo(r - c, b)
            path.lineTo(l + c, b)
            path.lineTo(l, b - c)
            path.lineTo(l, t + c)
        } else {
            path.moveTo(l + c, t)
            path.lineTo(r, t)
            path.lineTo(r, b - c)
            path.lineTo(r - c, b)
            path.lineTo(l, b)
            path.lineTo(l, t + c)
        }
        path.close()
        strokePaint.shader = LinearGradient(l, t, r, b, strokeFrom, strokeTo, Shader.TileMode.CLAMP)
        fillPaint.shader = if (fillFrom == fillTo) null
        else LinearGradient(l, t, r, t, fillFrom, fillTo, Shader.TileMode.CLAMP)
        if (fillFrom == fillTo) fillPaint.color = fillFrom
    }

    override fun draw(canvas: Canvas) {
        if (path.isEmpty) return
        if (glow != 0) {
            glowPaint.strokeWidth = 6f * d
            glowPaint.color = Neon.alpha(glow, glowAlpha / 3)
            canvas.drawPath(path, glowPaint)
            glowPaint.strokeWidth = 3.2f * d
            glowPaint.color = Neon.alpha(glow, glowAlpha * 3 / 5)
            canvas.drawPath(path, glowPaint)
        }
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
    }
}

/** Logo "N" miring dengan gradien cyan-biru-violet dan glow. */
class NeonLogoDrawable : FxDrawable() {
    private val path = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        color = Neon.alpha(Color.WHITE, 110)
    }

    override fun onBoundsChange(bounds: Rect) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        fun x(v: Float) = bounds.left + w * v
        fun y(v: Float) = bounds.top + h * v
        path.reset()
        path.moveTo(x(0.16f), y(0.88f))
        path.lineTo(x(0.16f), y(0.12f))
        path.lineTo(x(0.34f), y(0.12f))
        path.lineTo(x(0.66f), y(0.60f))
        path.lineTo(x(0.66f), y(0.12f))
        path.lineTo(x(0.84f), y(0.12f))
        path.lineTo(x(0.84f), y(0.88f))
        path.lineTo(x(0.66f), y(0.88f))
        path.lineTo(x(0.34f), y(0.40f))
        path.lineTo(x(0.34f), y(0.88f))
        path.close()
        fill.shader = LinearGradient(
            bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(),
            intArrayOf(Neon.CYAN, Neon.BLUE, Neon.VIOLET), null, Shader.TileMode.CLAMP
        )
        glowP.strokeWidth = w * 0.08f
        glowP.color = Neon.alpha(Neon.BLUE, 70)
        shine.strokeWidth = w * 0.015f
    }

    override fun draw(canvas: Canvas) {
        if (path.isEmpty) return
        val cy = bounds.exactCenterY()
        canvas.save()
        canvas.translate(0.14f * cy, 0f)
        canvas.skew(-0.14f, 0f)
        canvas.drawPath(path, glowP)
        canvas.drawPath(path, fill)
        canvas.drawPath(path, shine)
        canvas.restore()
    }
}

/** Ikon kubus heksagon (proyek aktif). */
class HexIconDrawable : FxDrawable() {
    private val hex = Path()
    private val top = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val topFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neon.alpha(Color.WHITE, 55)
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val vx = FloatArray(6)
    private val vy = FloatArray(6)
    private var cx = 0f
    private var cy = 0f

    override fun onBoundsChange(bounds: Rect) {
        cx = bounds.exactCenterX()
        cy = bounds.exactCenterY()
        val r = minOf(bounds.width(), bounds.height()) / 2f - 2f
        for (i in 0 until 6) {
            val a = Math.toRadians((-90 + 60 * i).toDouble())
            vx[i] = cx + (r * Math.cos(a)).toFloat()
            vy[i] = cy + (r * Math.sin(a)).toFloat()
        }
        hex.reset()
        hex.moveTo(vx[0], vy[0])
        for (i in 1 until 6) hex.lineTo(vx[i], vy[i])
        hex.close()
        top.reset()
        top.moveTo(vx[0], vy[0])
        top.lineTo(vx[1], vy[1])
        top.lineTo(cx, cy)
        top.lineTo(vx[5], vy[5])
        top.close()
        fill.shader = LinearGradient(
            bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(),
            Neon.BLUE, Neon.VIOLET, Shader.TileMode.CLAMP
        )
        line.strokeWidth = r * 0.08f
    }

    override fun draw(canvas: Canvas) {
        if (hex.isEmpty) return
        line.color = Neon.alpha(Neon.BLUE, 70)
        line.strokeWidth = line.strokeWidth.coerceAtLeast(1f)
        canvas.drawPath(hex, fill)
        canvas.drawPath(top, topFill)
        line.color = Neon.alpha(Color.WHITE, 130)
        for (i in intArrayOf(1, 3, 5)) canvas.drawLine(cx, cy, vx[i], vy[i], line)
        line.color = Neon.alpha(Neon.CYAN, 200)
        canvas.drawPath(hex, line)
    }
}

/** Ilustrasi rak server kecil dengan LED. */
class RackDrawable(ctx: Context) : FxDrawable() {
    private val d = density(ctx)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * d
    }
    private val led = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val n = 5
        val gap = 3f * d
        val uh = (b.height() - gap * (n - 1)) / n
        for (i in 0 until n) {
            val top = b.top + i * (uh + gap)
            rect.set(b.left + 1f, top, b.right - 1f, top + uh)
            fill.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                Color.parseColor("#1D3566"), Color.parseColor("#0A1330"), Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, 3f * d, 3f * d, fill)
            line.color = Neon.alpha(Neon.BLUE, 150)
            canvas.drawRoundRect(rect, 3f * d, 3f * d, line)
            val my = rect.centerY()
            line.color = Neon.alpha(Neon.BLUE, 100)
            canvas.drawLine(rect.left + 6f * d, my, rect.left + rect.width() * 0.5f, my, line)
            val lx = rect.right - 7f * d
            led.color = Neon.alpha(Neon.CYAN, 60)
            canvas.drawCircle(lx, my, 4f * d, led)
            led.color = Neon.CYAN
            canvas.drawCircle(lx, my, 2f * d, led)
        }
    }
}

/** Titik status bercahaya. */
class DotDrawable(ctx: Context, private val tint: Int) : FxDrawable() {
    private val d = density(ctx)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun getIntrinsicWidth(): Int = (14f * d).toInt()
    override fun getIntrinsicHeight(): Int = (14f * d).toInt()

    override fun draw(canvas: Canvas) {
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        p.color = Neon.alpha(tint, 45)
        canvas.drawCircle(cx, cy, 6.5f * d, p)
        p.color = Neon.alpha(tint, 90)
        canvas.drawCircle(cx, cy, 5f * d, p)
        p.color = tint
        canvas.drawCircle(cx, cy, 3.5f * d, p)
    }
}

object Ico {
    const val GLOBE = 0
    const val SHIELD = 1
    const val DB = 2
    const val BOLT = 3
    const val CODE = 4
    const val WIFI = 5
}

/** Ikon garis sederhana (viewBox 24x24). */
class IconDrawable(ctx: Context, private val type: Int, private val tint: Int, sizeDp: Int = 22) : FxDrawable() {
    private val size = (sizeDp * density(ctx)).toInt()
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = tint
    }
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neon.alpha(tint, 55)
    }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = tint
    }
    private val path = Path()
    private val oval = RectF()

    override fun getIntrinsicWidth(): Int = size
    override fun getIntrinsicHeight(): Int = size

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        val s = b.width() / 24f
        canvas.scale(s, s)
        when (type) {
            Ico.GLOBE -> {
                canvas.drawCircle(12f, 12f, 9f, stroke)
                oval.set(8f, 3f, 16f, 21f)
                canvas.drawOval(oval, stroke)
                canvas.drawLine(3f, 12f, 21f, 12f, stroke)
            }
            Ico.SHIELD -> {
                path.reset()
                path.moveTo(12f, 3f)
                path.lineTo(19f, 6f)
                path.lineTo(19f, 12f)
                path.cubicTo(19f, 16.5f, 16f, 19.5f, 12f, 21f)
                path.cubicTo(8f, 19.5f, 5f, 16.5f, 5f, 12f)
                path.lineTo(5f, 6f)
                path.close()
                canvas.drawPath(path, soft)
                canvas.drawPath(path, stroke)
                canvas.drawCircle(12f, 11f, 1.8f, solid)
            }
            Ico.DB -> {
                oval.set(5f, 3.5f, 19f, 8.5f)
                canvas.drawOval(oval, stroke)
                canvas.drawLine(5f, 6f, 5f, 18f, stroke)
                canvas.drawLine(19f, 6f, 19f, 18f, stroke)
                oval.set(5f, 9.5f, 19f, 14.5f)
                canvas.drawArc(oval, 0f, 180f, false, stroke)
                oval.set(5f, 15.5f, 19f, 20.5f)
                canvas.drawArc(oval, 0f, 180f, false, stroke)
            }
            Ico.BOLT -> {
                path.reset()
                path.moveTo(13f, 2f)
                path.lineTo(5f, 13.5f)
                path.lineTo(11f, 13.5f)
                path.lineTo(10f, 22f)
                path.lineTo(19f, 10f)
                path.lineTo(13f, 10f)
                path.close()
                canvas.drawPath(path, solid)
            }
            Ico.CODE -> {
                path.reset()
                path.moveTo(8f, 7f)
                path.lineTo(3f, 12f)
                path.lineTo(8f, 17f)
                path.moveTo(16f, 7f)
                path.lineTo(21f, 12f)
                path.lineTo(16f, 17f)
                canvas.drawPath(path, stroke)
                canvas.drawLine(14f, 5f, 10f, 19f, stroke)
            }
            Ico.WIFI -> {
                canvas.drawCircle(6f, 18f, 1.8f, solid)
                oval.set(0f, 12f, 12f, 24f)
                canvas.drawArc(oval, 270f, 90f, false, stroke)
                oval.set(-6f, 6f, 18f, 30f)
                canvas.drawArc(oval, 270f, 90f, false, stroke)
            }
        }
        canvas.restore()
    }
}
