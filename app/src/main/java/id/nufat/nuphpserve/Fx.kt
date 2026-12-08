package id.nufat.nuphpserve

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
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

/** Bentuk sudut terpotong (chamfer) + garis tepi gradien + glow neon berlapis. */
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
    strokeDp: Float = 1.25f,
    private val verticalFill: Boolean = true,
    private val cornerAccent: Boolean = false
) : FxDrawable() {
    private val d = density(ctx)
    private val cut = cutDp * d
    private val strokeW = strokeDp * d
    private val inset = if (glow != 0) 3.5f * d else strokeW / 2f + 0.5f
    private val path = Path()
    private val accentTl = Path()
    private val accentBr = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2.2f * d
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

        if (cornerAccent) {
            val leg = minOf(38f * d, (r - l) * 0.25f)
            accentTl.reset()
            accentTl.moveTo(l, t + c + leg * 0.5f)
            accentTl.lineTo(l, t + c)
            accentTl.lineTo(l + c, t)
            accentTl.lineTo(l + c + leg, t)

            accentBr.reset()
            accentBr.moveTo(r, b - c - leg * 0.5f)
            accentBr.lineTo(r, b - c)
            accentBr.lineTo(r - c, b)
            accentBr.lineTo(r - c - leg, b)
        }

        strokePaint.shader = LinearGradient(l, t, r, b, strokeFrom, strokeTo, Shader.TileMode.CLAMP)
        fillPaint.shader = if (fillFrom == fillTo) {
            null
        } else if (verticalFill) {
            LinearGradient(l, t, l, b, fillFrom, fillTo, Shader.TileMode.CLAMP)
        } else {
            LinearGradient(l, t, r, t, fillFrom, fillTo, Shader.TileMode.CLAMP)
        }
        if (fillFrom == fillTo) fillPaint.color = fillFrom
    }

    override fun draw(canvas: Canvas) {
        if (path.isEmpty) return
        if (glow != 0 && glowAlpha > 0) {
            glowPaint.strokeWidth = 7.5f * d
            glowPaint.color = Neon.alpha(glow, (glowAlpha * 0.22f).toInt())
            canvas.drawPath(path, glowPaint)
            glowPaint.strokeWidth = 4.2f * d
            glowPaint.color = Neon.alpha(glow, (glowAlpha * 0.45f).toInt())
            canvas.drawPath(path, glowPaint)
            glowPaint.strokeWidth = 2.2f * d
            glowPaint.color = Neon.alpha(glow, (glowAlpha * 0.72f).toInt())
            canvas.drawPath(path, glowPaint)
        }
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
        if (cornerAccent) {
            accentPaint.color = Neon.alpha(Neon.CYAN, 235)
            canvas.drawPath(accentTl, accentPaint)
            accentPaint.color = Neon.alpha(strokeTo, 235)
            canvas.drawPath(accentBr, accentPaint)
        }
    }
}

/** Tombol hero heksagonal ujung runcing + frame bevel neon + gloss atas (Stop / Start). */
class HeroButtonDrawable(
    ctx: Context,
    private val isStop: Boolean
) : FxDrawable() {
    private val d = density(ctx)
    private val outerPath = Path()
    private val innerPath = Path()
    private val glossPath = Path()

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val outerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val outerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.6f * d
    }
    private val innerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val innerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.2f * d
    }
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private fun buildHex(p: Path, l: Float, t: Float, r: Float, b: Float, tip: Float) {
        val my = (t + b) / 2f
        p.reset()
        p.moveTo(l + tip, t)
        p.lineTo(r - tip, t)
        p.lineTo(r, my)
        p.lineTo(r - tip, b)
        p.lineTo(l + tip, b)
        p.lineTo(l, my)
        p.close()
    }

    override fun onBoundsChange(bounds: Rect) {
        val pad = 4.5f * d
        val l = bounds.left + pad
        val t = bounds.top + pad
        val r = bounds.right - pad
        val b = bounds.bottom - pad
        val h = b - t
        if (r - l <= 0f || h <= 0f) {
            outerPath.reset()
            return
        }
        val tip = minOf(h * 0.44f, (r - l) * 0.14f)
        buildHex(outerPath, l, t, r, b, tip)

        val gap = 3.2f * d
        buildHex(innerPath, l + gap * 1.15f, t + gap, r - gap * 1.15f, b - gap, (tip - gap * 0.8f).coerceAtLeast(4f))

        val my = (t + b) / 2f
        glossPath.reset()
        glossPath.moveTo(l + gap * 1.15f + (tip - gap * 0.8f), t + gap)
        glossPath.lineTo(r - gap * 1.15f - (tip - gap * 0.8f), t + gap)
        glossPath.lineTo(r - gap * 1.15f - (tip - gap * 0.8f) * 0.18f, my)
        glossPath.lineTo(l + gap * 1.15f + (tip - gap * 0.8f) * 0.18f, my)
        glossPath.close()

        if (isStop) {
            outerFill.shader = LinearGradient(
                l, t, r, b,
                intArrayOf(Color.parseColor("#551226"), Color.parseColor("#2A0C22"), Color.parseColor("#551226")),
                null, Shader.TileMode.CLAMP
            )
            outerStroke.shader = LinearGradient(
                l, t, r, b,
                intArrayOf(Color.parseColor("#FF9EAA"), Color.parseColor("#6EE7FF"), Color.parseColor("#FF7A90")),
                null, Shader.TileMode.CLAMP
            )
            innerFill.shader = LinearGradient(
                l, t, l, b,
                intArrayOf(Color.parseColor("#FF3B53"), Color.parseColor("#E61634"), Color.parseColor("#B80B24")),
                null, Shader.TileMode.CLAMP
            )
            innerStroke.shader = LinearGradient(
                l, t, l, b,
                Color.parseColor("#FFCCD3"), Color.parseColor("#FF5268"), Shader.TileMode.CLAMP
            )
        } else {
            outerFill.shader = LinearGradient(
                l, t, r, b,
                intArrayOf(Color.parseColor("#0B3554"), Color.parseColor("#091E3A"), Color.parseColor("#1D2666")),
                null, Shader.TileMode.CLAMP
            )
            outerStroke.shader = LinearGradient(
                l, t, r, b,
                intArrayOf(Color.parseColor("#9CF8FF"), Neon.CYAN, Neon.VIOLET),
                null, Shader.TileMode.CLAMP
            )
            innerFill.shader = LinearGradient(
                l, t, l, b,
                intArrayOf(Color.parseColor("#00E5FF"), Color.parseColor("#1890FF"), Color.parseColor("#1558D6")),
                null, Shader.TileMode.CLAMP
            )
            innerStroke.shader = LinearGradient(
                l, t, l, b,
                Color.parseColor("#D8FCFF"), Color.parseColor("#4FACFE"), Shader.TileMode.CLAMP
            )
        }

        glossPaint.shader = LinearGradient(
            l, t + gap, l, my,
            Neon.alpha(Color.WHITE, 78), Neon.alpha(Color.WHITE, 8), Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (outerPath.isEmpty) return
        val gColor = if (isStop) Color.parseColor("#FF2A47") else Neon.CYAN
        glowPaint.strokeWidth = 10f * d
        glowPaint.color = Neon.alpha(gColor, 34)
        canvas.drawPath(outerPath, glowPaint)
        glowPaint.strokeWidth = 5.5f * d
        glowPaint.color = Neon.alpha(gColor, 72)
        canvas.drawPath(outerPath, glowPaint)
        glowPaint.strokeWidth = 2.6f * d
        glowPaint.color = Neon.alpha(gColor, 115)
        canvas.drawPath(outerPath, glowPaint)

        canvas.drawPath(outerPath, outerFill)
        canvas.drawPath(outerPath, outerStroke)
        canvas.drawPath(innerPath, innerFill)
        canvas.drawPath(glossPath, glossPaint)
        canvas.drawPath(innerPath, innerStroke)
    }
}

/** Kapsul bulat penuh dengan glow neon (Status RUNNING/STOPPED & tombol Switch). */
class PillGlowDrawable(
    ctx: Context,
    private val accent: Int,
    private val fillTop: Int,
    private val fillBottom: Int = fillTop,
    private val glowAlpha: Int = 80
) : FxDrawable() {
    private val d = density(ctx)
    private val rect = RectF()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.3f * d
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun onBoundsChange(bounds: Rect) {
        val inset = 3f * d
        rect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
        if (rect.width() <= 0f || rect.height() <= 0f) return
        fillPaint.shader = LinearGradient(rect.left, rect.top, rect.left, rect.bottom, fillTop, fillBottom, Shader.TileMode.CLAMP)
        strokePaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            Neon.alpha(accent, 235), Neon.alpha(accent, 145), Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rect.isEmpty) return
        val r = rect.height() / 2f
        if (glowAlpha > 0) {
            glowPaint.strokeWidth = 6f * d
            glowPaint.color = Neon.alpha(accent, (glowAlpha * 0.28f).toInt())
            canvas.drawRoundRect(rect, r, r, glowPaint)
            glowPaint.strokeWidth = 3f * d
            glowPaint.color = Neon.alpha(accent, (glowAlpha * 0.58f).toInt())
            canvas.drawRoundRect(rect, r, r, glowPaint)
        }
        canvas.drawRoundRect(rect, r, r, fillPaint)
        canvas.drawRoundRect(rect, r, r, strokePaint)
    }
}

/** Logo "N" ribbon 3D miring dengan gradien cyan-biru-violet-magenta dan glow. */
class NeonLogoDrawable : FxDrawable() {
    private val leftBar = Path()
    private val rightBar = Path()
    private val diagBar = Path()
    private val fullPath = Path()

    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val leftFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rightFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val diagFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        color = Neon.alpha(Color.WHITE, 130)
    }

    override fun onBoundsChange(bounds: Rect) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        fun x(v: Float) = bounds.left + w * v
        fun y(v: Float) = bounds.top + h * v

        leftBar.reset()
        leftBar.moveTo(x(0.14f), y(0.86f))
        leftBar.lineTo(x(0.24f), y(0.14f))
        leftBar.lineTo(x(0.41f), y(0.14f))
        leftBar.lineTo(x(0.31f), y(0.86f))
        leftBar.close()

        rightBar.reset()
        rightBar.moveTo(x(0.59f), y(0.86f))
        rightBar.lineTo(x(0.69f), y(0.14f))
        rightBar.lineTo(x(0.86f), y(0.14f))
        rightBar.lineTo(x(0.76f), y(0.86f))
        rightBar.close()

        diagBar.reset()
        diagBar.moveTo(x(0.24f), y(0.14f))
        diagBar.lineTo(x(0.42f), y(0.14f))
        diagBar.lineTo(x(0.76f), y(0.86f))
        diagBar.lineTo(x(0.58f), y(0.86f))
        diagBar.close()

        fullPath.reset()
        fullPath.addPath(leftBar)
        fullPath.addPath(rightBar)
        fullPath.addPath(diagBar)

        glowP.shader = RadialGradient(
            bounds.exactCenterX(), bounds.exactCenterY(), w * 0.56f,
            Neon.alpha(Neon.CYAN, 95), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        leftFill.shader = LinearGradient(
            x(0.14f), y(0.14f), x(0.35f), y(0.86f),
            Color.parseColor("#2EF8FF"), Color.parseColor("#1D8BFF"), Shader.TileMode.CLAMP
        )
        rightFill.shader = LinearGradient(
            x(0.60f), y(0.14f), x(0.86f), y(0.86f),
            Color.parseColor("#5B8CFF"), Color.parseColor("#B04CFF"), Shader.TileMode.CLAMP
        )
        diagFill.shader = LinearGradient(
            x(0.24f), y(0.14f), x(0.76f), y(0.86f),
            intArrayOf(Color.parseColor("#6CF9FF"), Color.parseColor("#4B7BFF"), Color.parseColor("#C24DFF")),
            null, Shader.TileMode.CLAMP
        )
        rim.strokeWidth = (w * 0.018f).coerceAtLeast(1f)
    }

    override fun draw(canvas: Canvas) {
        if (leftBar.isEmpty) return
        canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), bounds.width() * 0.54f, glowP)
        canvas.drawPath(leftBar, leftFill)
        canvas.drawPath(rightBar, rightFill)
        canvas.drawPath(diagBar, diagFill)
        canvas.drawPath(diagBar, rim)
    }
}

/** Ikon kubus 3D isometrik dengan 3 sisi nyata (cyan / biru / ungu). */
class HexIconDrawable : FxDrawable() {
    private val topFace = Path()
    private val leftFace = Path()
    private val rightFace = Path()
    private val outline = Path()
    private val topPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    override fun onBoundsChange(bounds: Rect) {
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        val r = minOf(bounds.width(), bounds.height()) * 0.45f
        val vx = FloatArray(6)
        val vy = FloatArray(6)
        for (i in 0 until 6) {
            val a = Math.toRadians((-90 + 60 * i).toDouble())
            vx[i] = cx + (r * Math.cos(a)).toFloat()
            vy[i] = cy + (r * Math.sin(a)).toFloat()
        }

        outline.reset()
        outline.moveTo(vx[0], vy[0])
        for (i in 1 until 6) outline.lineTo(vx[i], vy[i])
        outline.close()

        topFace.reset()
        topFace.moveTo(vx[0], vy[0])
        topFace.lineTo(vx[1], vy[1])
        topFace.lineTo(cx, cy)
        topFace.lineTo(vx[5], vy[5])
        topFace.close()

        rightFace.reset()
        rightFace.moveTo(cx, cy)
        rightFace.lineTo(vx[1], vy[1])
        rightFace.lineTo(vx[2], vy[2])
        rightFace.lineTo(vx[3], vy[3])
        rightFace.close()

        leftFace.reset()
        leftFace.moveTo(cx, cy)
        leftFace.lineTo(vx[3], vy[3])
        leftFace.lineTo(vx[4], vy[4])
        leftFace.lineTo(vx[5], vy[5])
        leftFace.close()

        topPaint.shader = LinearGradient(
            vx[5], vy[0], vx[1], cy,
            Color.parseColor("#54F6FF"), Color.parseColor("#2DA8FF"), Shader.TileMode.CLAMP
        )
        leftPaint.shader = LinearGradient(
            vx[5], vy[5], vx[3], vy[3],
            Color.parseColor("#3B82F6"), Color.parseColor("#2E3AA8"), Shader.TileMode.CLAMP
        )
        rightPaint.shader = LinearGradient(
            cx, cy, vx[2], vy[2],
            Color.parseColor("#8B5CF6"), Color.parseColor("#6D28D9"), Shader.TileMode.CLAMP
        )
        glowPaint.shader = RadialGradient(
            cx, cy, r * 1.25f,
            Neon.alpha(Neon.CYAN, 85), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        line.strokeWidth = (r * 0.06f).coerceAtLeast(1f)
    }

    override fun draw(canvas: Canvas) {
        if (outline.isEmpty) return
        canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), minOf(bounds.width(), bounds.height()) * 0.5f, glowPaint)
        canvas.drawPath(leftFace, leftPaint)
        canvas.drawPath(rightFace, rightPaint)
        canvas.drawPath(topFace, topPaint)
        line.color = Neon.alpha(Color.WHITE, 155)
        canvas.drawPath(outline, line)
    }
}

/** Ilustrasi rak server 3D perspektif dengan LED cyan & fade bawah. */
class RackDrawable(ctx: Context) : FxDrawable() {
    private val d = density(ctx)
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val topPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.9f * d
    }
    private val ledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val x0 = b.left.toFloat()
        val y0 = b.top.toFloat()

        // Top face (3D perspective)
        val split = x0 + w * 0.62f
        val topDrop = 9f * d
        path.reset()
        path.moveTo(x0, y0 + topDrop)
        path.lineTo(split, y0)
        path.lineTo(x0 + w, y0 + topDrop * 0.7f)
        path.lineTo(x0 + w * 0.38f, y0 + topDrop * 1.7f)
        path.close()
        topPaint.shader = LinearGradient(
            x0, y0, x0 + w, y0 + topDrop * 1.7f,
            Color.parseColor("#38BDF8"), Color.parseColor("#132952"), Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, topPaint)

        // 6 server blade units with alpha fade toward bottom
        val units = 6
        val startY = y0 + topDrop * 1.15f
        val availH = h - topDrop * 1.4f
        val gap = 2.4f * d
        val uh = (availH - gap * (units - 1)) / units

        for (i in 0 until units) {
            val fade = (1f - i * 0.14f).coerceAtLeast(0.18f)
            val a = (240 * fade).toInt()
            val uy = startY + i * (uh + gap)

            // Front-left face (angled up to split)
            path.reset()
            path.moveTo(x0, uy + 4f * d)
            path.lineTo(split, uy - 2f * d)
            path.lineTo(split, uy + uh - 2f * d)
            path.lineTo(x0, uy + uh + 4f * d)
            path.close()
            bodyPaint.shader = LinearGradient(
                x0, uy, split, uy + uh,
                Neon.alpha(Color.parseColor("#1A3568"), a),
                Neon.alpha(Color.parseColor("#0B1633"), a),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, bodyPaint)
            linePaint.color = Neon.alpha(Neon.CYAN, (130 * fade).toInt())
            canvas.drawPath(path, linePaint)

            // Right side face
            path.reset()
            path.moveTo(split, uy - 2f * d)
            path.lineTo(x0 + w, uy + 3f * d)
            path.lineTo(x0 + w, uy + uh + 3f * d)
            path.lineTo(split, uy + uh - 2f * d)
            path.close()
            sidePaint.color = Neon.alpha(Color.parseColor("#071026"), a)
            canvas.drawPath(path, sidePaint)
            linePaint.color = Neon.alpha(Neon.BLUE, (95 * fade).toInt())
            canvas.drawPath(path, linePaint)

            // Cyan glowing LEDs on front face
            val midY = uy + uh * 0.5f + 0.8f * d
            val lx1 = split - 12f * d
            val lx2 = split - 6.5f * d
            for (lx in floatArrayOf(lx1, lx2)) {
                ledPaint.color = Neon.alpha(Neon.CYAN, (75 * fade).toInt())
                canvas.drawCircle(lx, midY, 3.2f * d, ledPaint)
                ledPaint.color = Neon.alpha(Color.parseColor("#7CF8FF"), (255 * fade).toInt())
                canvas.drawCircle(lx, midY, 1.35f * d, ledPaint)
            }
        }
    }
}

/** 3 garis miring tebal cyan menyala untuk judul Services. */
class SlashAccentDrawable(ctx: Context) : FxDrawable() {
    private val d = density(ctx)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()

    override fun getIntrinsicWidth(): Int = (28f * d).toInt()
    override fun getIntrinsicHeight(): Int = (16f * d).toInt()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val h = b.height().toFloat()
        val w = b.width().toFloat()
        val barW = w * 0.19f
        val skew = h * 0.34f
        val step = w * 0.30f

        p.shader = LinearGradient(
            b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
            Neon.CYAN, Neon.BLUE, Shader.TileMode.CLAMP
        )
        glow.color = Neon.alpha(Neon.CYAN, 55)

        for (i in 0 until 3) {
            val sx = b.left + i * step
            path.reset()
            path.moveTo(sx + skew, b.top.toFloat())
            path.lineTo(sx + skew + barW, b.top.toFloat())
            path.lineTo(sx + barW, b.bottom.toFloat())
            path.lineTo(sx, b.bottom.toFloat())
            path.close()
            canvas.drawPath(path, p)
        }
    }
}

/** Titik status bercahaya dengan inti terang. */
class DotDrawable(ctx: Context, private val tint: Int) : FxDrawable() {
    private val d = density(ctx)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun getIntrinsicWidth(): Int = (14f * d).toInt()
    override fun getIntrinsicHeight(): Int = (14f * d).toInt()

    override fun draw(canvas: Canvas) {
        val cx = bounds.exactCenterX()
        val cy = bounds.exactCenterY()
        p.color = Neon.alpha(tint, 42)
        canvas.drawCircle(cx, cy, 6.5f * d, p)
        p.color = Neon.alpha(tint, 105)
        canvas.drawCircle(cx, cy, 4.7f * d, p)
        p.color = tint
        canvas.drawCircle(cx, cy, 3.2f * d, p)
        p.color = Neon.alpha(Color.WHITE, 160)
        canvas.drawCircle(cx - 0.6f * d, cy - 0.6f * d, 1.1f * d, p)
    }
}

object Ico {
    const val GLOBE = 0
    const val SHIELD = 1
    const val DB = 2
    const val BOLT = 3
    const val CODE = 4
    const val WIFI = 5
    const val SWITCH = 6
    const val LINK = 7
    const val COPY = 8
    const val EXTERNAL = 9
    const val GEAR = 10
    const val PLAY = 11
    const val STOP_SQ = 12
}

/** Ikon vektor tajam bergaya duotone/neon (viewBox 24x24). */
class IconDrawable(ctx: Context, private val type: Int, private val tint: Int, sizeDp: Int = 22) : FxDrawable() {
    private val size = (sizeDp * density(ctx)).toInt()
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.1f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = tint
    }
    private val soft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neon.alpha(tint, 75)
    }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = tint
    }
    private val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#161005")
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
                canvas.drawCircle(12f, 12f, 9f, soft)
                canvas.drawCircle(12f, 12f, 9f, stroke)
                oval.set(7.5f, 3f, 16.5f, 21f)
                canvas.drawOval(oval, stroke)
                canvas.drawLine(3f, 12f, 21f, 12f, stroke)
                oval.set(4.5f, 6.2f, 19.5f, 9.8f)
                canvas.drawArc(oval, 15f, 150f, false, stroke)
                oval.set(4.5f, 14.2f, 19.5f, 17.8f)
                canvas.drawArc(oval, 195f, 150f, false, stroke)
            }
            Ico.SHIELD -> {
                path.reset()
                path.moveTo(12f, 2.5f)
                path.lineTo(19.5f, 5.5f)
                path.lineTo(19.5f, 11.8f)
                path.cubicTo(19.5f, 16.8f, 16.2f, 20f, 12f, 21.5f)
                path.cubicTo(7.8f, 20f, 4.5f, 16.8f, 4.5f, 11.8f)
                path.lineTo(4.5f, 5.5f)
                path.close()
                canvas.drawPath(path, solid)
                canvas.drawCircle(12f, 10.5f, 2.1f, dark)
                oval.set(10.8f, 11.8f, 13.2f, 16.2f)
                canvas.drawRoundRect(oval, 1f, 1f, dark)
            }
            Ico.DB -> {
                oval.set(4.5f, 3f, 19.5f, 8.2f)
                canvas.drawOval(oval, soft)
                canvas.drawOval(oval, stroke)
                canvas.drawLine(4.5f, 5.6f, 4.5f, 18.2f, stroke)
                canvas.drawLine(19.5f, 5.6f, 19.5f, 18.2f, stroke)
                oval.set(4.5f, 9.2f, 19.5f, 14.4f)
                canvas.drawArc(oval, 0f, 180f, false, stroke)
                oval.set(4.5f, 15.2f, 19.5f, 20.4f)
                canvas.drawArc(oval, 0f, 180f, false, stroke)
            }
            Ico.BOLT -> {
                path.reset()
                path.moveTo(13.5f, 2f)
                path.lineTo(5f, 13.2f)
                path.lineTo(11.2f, 13.2f)
                path.lineTo(9.8f, 22f)
                path.lineTo(19f, 10.2f)
                path.lineTo(12.8f, 10.2f)
                path.close()
                canvas.drawPath(path, solid)
            }
            Ico.CODE -> {
                stroke.strokeWidth = 2.4f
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
                stroke.strokeWidth = 2.4f
                canvas.drawCircle(6f, 18f, 2.1f, solid)
                oval.set(-0.5f, 11.5f, 12.5f, 24.5f)
                canvas.drawArc(oval, 270f, 90f, false, stroke)
                oval.set(-6f, 6f, 18f, 30f)
                canvas.drawArc(oval, 270f, 90f, false, stroke)
            }
            Ico.SWITCH -> {
                stroke.strokeWidth = 2.2f
                // Top arrow right
                canvas.drawLine(4f, 8.5f, 19f, 8.5f, stroke)
                canvas.drawLine(15.5f, 5f, 19.5f, 8.5f, stroke)
                canvas.drawLine(15.5f, 12f, 19.5f, 8.5f, stroke)
                // Bottom arrow left
                canvas.drawLine(5f, 15.5f, 20f, 15.5f, stroke)
                canvas.drawLine(8.5f, 12f, 4.5f, 15.5f, stroke)
                canvas.drawLine(8.5f, 19f, 4.5f, 15.5f, stroke)
            }
            Ico.LINK -> {
                stroke.strokeWidth = 2.1f
                canvas.save()
                canvas.rotate(-45f, 12f, 12f)
                oval.set(4f, 8.5f, 11.5f, 15.5f)
                canvas.drawRoundRect(oval, 3.5f, 3.5f, stroke)
                oval.set(12.5f, 8.5f, 20f, 15.5f)
                canvas.drawRoundRect(oval, 3.5f, 3.5f, stroke)
                canvas.drawLine(9.5f, 12f, 14.5f, 12f, stroke)
                canvas.restore()
            }
            Ico.COPY -> {
                stroke.strokeWidth = 1.9f
                oval.set(8.5f, 8.5f, 19.5f, 20.5f)
                canvas.drawRoundRect(oval, 2f, 2f, stroke)
                path.reset()
                path.moveTo(6f, 15.5f)
                path.lineTo(5f, 15.5f)
                path.lineTo(5f, 4.5f)
                path.lineTo(15.5f, 4.5f)
                path.lineTo(15.5f, 6f)
                canvas.drawPath(path, stroke)
            }
            Ico.EXTERNAL -> {
                stroke.strokeWidth = 2.1f
                path.reset()
                path.moveTo(18f, 13.5f)
                path.lineTo(18f, 19f)
                path.lineTo(5f, 19f)
                path.lineTo(5f, 6f)
                path.lineTo(10.5f, 6f)
                canvas.drawPath(path, stroke)
                canvas.drawLine(14f, 5f, 19.5f, 5f, stroke)
                canvas.drawLine(19.5f, 5f, 19.5f, 10.5f, stroke)
                canvas.drawLine(11f, 13.5f, 19.5f, 5f, stroke)
            }
            Ico.GEAR -> {
                stroke.strokeWidth = 2.4f
                canvas.drawCircle(12f, 12f, 5.2f, stroke)
                canvas.drawCircle(12f, 12f, 2.2f, solid)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val x1 = 12f + (6.8f * Math.cos(a)).toFloat()
                    val y1 = 12f + (6.8f * Math.sin(a)).toFloat()
                    val x2 = 12f + (9.6f * Math.cos(a)).toFloat()
                    val y2 = 12f + (9.6f * Math.sin(a)).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, stroke)
                }
            }
            Ico.PLAY -> {
                path.reset()
                path.moveTo(7f, 4.8f)
                path.lineTo(19.5f, 12f)
                path.lineTo(7f, 19.2f)
                path.close()
                canvas.drawPath(path, solid)
            }
            Ico.STOP_SQ -> {
                oval.set(5f, 5f, 19f, 19f)
                canvas.drawRoundRect(oval, 3.2f, 3.2f, solid)
            }
        }
        canvas.restore()
    }
}
