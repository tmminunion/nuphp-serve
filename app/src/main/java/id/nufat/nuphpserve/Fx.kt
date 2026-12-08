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

/**
 * Bentuk sudut terpotong (chamfer) dengan efek 3D emboss modern:
 * - Drop shadow lembut di bawah untuk kedalaman
 * - Multi-layer neon outer glow
 * - Glass surface gradient + top specular sheen
 * - Inner bevel emboss (top light edge + bottom dark edge)
 * - Specular corner accents
 */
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
    private val cornerAccent: Boolean = false,
    private val emboss: Boolean = true,
    private val glassSheen: Boolean = true
) : FxDrawable() {
    private val d = density(ctx)
    private val cut = cutDp * d
    private val strokeW = strokeDp * d
    private val inset = if (glow != 0) 4f * d else strokeW / 2f + 1.5f * d

    private val path = Path()
    private val shadowPath = Path()
    private val innerBevelTop = Path()
    private val innerBevelBot = Path()
    private val accentTl = Path()
    private val accentBr = Path()

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val innerBloomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val bevelTopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.2f * d
    }
    private val bevelBotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.3f * d
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 2.1f * d
    }

    init {
        strokePaint.strokeWidth = strokeW
        fillPaint.color = fillFrom
    }

    private fun buildChamfer(p: Path, l: Float, t: Float, r: Float, b: Float, c: Float) {
        p.reset()
        if (allCorners) {
            p.moveTo(l + c, t)
            p.lineTo(r - c, t)
            p.lineTo(r, t + c)
            p.lineTo(r, b - c)
            p.lineTo(r - c, b)
            p.lineTo(l + c, b)
            p.lineTo(l, b - c)
            p.lineTo(l, t + c)
        } else {
            p.moveTo(l + c, t)
            p.lineTo(r, t)
            p.lineTo(r, b - c)
            p.lineTo(r - c, b)
            p.lineTo(l, b)
            p.lineTo(l, t + c)
        }
        p.close()
    }

    override fun onBoundsChange(bounds: Rect) {
        val l = bounds.left + inset
        val t = bounds.top + inset
        val r = bounds.right - inset
        val b = bounds.bottom - inset
        val w = r - l
        val h = b - t
        if (w <= 0f || h <= 0f) {
            path.reset()
            return
        }
        val c = minOf(cut, w / 3f, h / 2f).coerceAtLeast(0f)
        buildChamfer(path, l, t, r, b, c)
        buildChamfer(shadowPath, l + 0.5f * d, t + 3.2f * d, r - 0.5f * d, b + 3.6f * d, c)

        // Inner bevel highlights (top light + bottom dark) for 3D emboss feel
        val bi = 1.6f * d
        val bc = (c - bi * 0.5f).coerceAtLeast(0f)
        innerBevelTop.reset()
        innerBevelTop.moveTo(l + bi, t + bc + bi + minOf(18f * d, h * 0.25f))
        innerBevelTop.lineTo(l + bi, t + bc + bi)
        innerBevelTop.lineTo(l + bc + bi, t + bi)
        innerBevelTop.lineTo(r - bc - bi, t + bi)
        innerBevelTop.lineTo(r - bi, t + bc + bi)

        innerBevelBot.reset()
        innerBevelBot.moveTo(l + bi, b - bc - bi)
        innerBevelBot.lineTo(l + bc + bi, b - bi)
        innerBevelBot.lineTo(r - bc - bi, b - bi)
        innerBevelBot.lineTo(r - bi, b - bc - bi)

        bevelTopPaint.shader = LinearGradient(
            l, t, r, t,
            intArrayOf(Neon.alpha(Color.WHITE, 45), Neon.alpha(Color.WHITE, 130), Neon.alpha(Color.WHITE, 40)),
            null, Shader.TileMode.CLAMP
        )
        bevelBotPaint.color = Neon.alpha(Color.parseColor("#01030A"), 175)

        if (cornerAccent) {
            val leg = minOf(42f * d, w * 0.26f)
            accentTl.reset()
            accentTl.moveTo(l, t + c + leg * 0.45f)
            accentTl.lineTo(l, t + c)
            accentTl.lineTo(l + c, t)
            accentTl.lineTo(l + c + leg, t)

            accentBr.reset()
            accentBr.moveTo(r, b - c - leg * 0.45f)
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

        // Subtle diagonal glass reflection sheen on upper half
        sheenPaint.shader = LinearGradient(
            l, t, l + w * 0.35f, t + h * 0.58f,
            intArrayOf(Neon.alpha(Color.WHITE, 34), Neon.alpha(Color.WHITE, 10), Color.TRANSPARENT),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP
        )

        // Subtle inner radial bloom at top center from glow color
        val bloomCol = if (glow != 0) glow else strokeFrom
        innerBloomPaint.shader = RadialGradient(
            l + w * 0.5f, t + h * 0.08f, maxOf(w, h) * 0.65f,
            Neon.alpha(bloomCol, 34), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (path.isEmpty) return

        // 1. Soft drop shadow underneath for 3D lift
        if (emboss) {
            shadowPaint.color = Neon.alpha(Color.BLACK, 115)
            canvas.drawPath(shadowPath, shadowPaint)
        }

        // 2. Layered outer neon bloom
        if (glow != 0 && glowAlpha > 0) {
            glowPaint.strokeWidth = 8.5f * d
            glowPaint.color = Neon.alpha(glow, (glowAlpha * 0.18f).toInt())
            canvas.drawPath(path, glowPaint)
            glowPaint.strokeWidth = 4.8f * d
            glowPaint.color = Neon.alpha(glow, (glowAlpha * 0.38f).toInt())
            canvas.drawPath(path, glowPaint)
            glowPaint.strokeWidth = 2.4f * d
            glowPaint.color = Neon.alpha(glow, (glowAlpha * 0.65f).toInt())
            canvas.drawPath(path, glowPaint)
        }

        // 3. Base glass fill + inner ambient bloom + diagonal glass sheen
        canvas.drawPath(path, fillPaint)
        if (glassSheen) {
            canvas.save()
            canvas.clipPath(path)
            canvas.drawPath(path, innerBloomPaint)
            canvas.drawPath(path, sheenPaint)
            canvas.restore()
        }

        // 4. Inner 3D emboss bevel (top highlight + bottom shadow)
        if (emboss) {
            canvas.drawPath(innerBevelTop, bevelTopPaint)
            canvas.drawPath(innerBevelBot, bevelBotPaint)
        }

        // 5. Crisp gradient neon border
        canvas.drawPath(path, strokePaint)

        // 6. Specular corner accents
        if (cornerAccent) {
            accentPaint.color = Neon.alpha(Color.parseColor("#9CF8FF"), 235)
            canvas.drawPath(accentTl, accentPaint)
            accentPaint.color = Neon.alpha(strokeTo, 235)
            canvas.drawPath(accentBr, accentPaint)
        }
    }
}

/**
 * Tombol hero heksagonal ujung runcing dengan 3D emboss tebal:
 * - Drop shadow gelap + outer neon bloom lebar
 * - Metallic outer bezel housing dengan bevel atas terang & bawah gelap
 * - Raised inner gem-like body dengan radial center bloom & top glass gloss
 */
class HeroButtonDrawable(
    ctx: Context,
    private val isStop: Boolean
) : FxDrawable() {
    private val d = density(ctx)
    private val shadowPath = Path()
    private val outerPath = Path()
    private val innerPath = Path()
    private val glossPath = Path()
    private val innerTopEdge = Path()
    private val innerBotEdge = Path()

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neon.alpha(Color.BLACK, 145)
    }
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
    private val centerBloom = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val innerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 1.15f * d
    }
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val embossTop = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.6f * d
        color = Neon.alpha(Color.WHITE, 195)
    }
    private val embossBot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.8f * d
        color = Neon.alpha(Color.BLACK, 130)
    }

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
        val pad = 5f * d
        val l = bounds.left + pad
        val t = bounds.top + pad
        val r = bounds.right - pad
        val b = bounds.bottom - pad
        val h = b - t
        val w = r - l
        if (w <= 0f || h <= 0f) {
            outerPath.reset()
            return
        }
        val tip = minOf(h * 0.44f, w * 0.14f)
        buildHex(shadowPath, l, t + 4f * d, r, b + 4.5f * d, tip)
        buildHex(outerPath, l, t, r, b, tip)

        val gx = 4.2f * d
        val gy = 3.5f * d
        val il = l + gx
        val it = t + gy
        val ir = r - gx
        val ib = b - gy
        val itip = (tip - gy * 0.85f).coerceAtLeast(4f)
        buildHex(innerPath, il, it, ir, ib, itip)

        val my = (it + ib) / 2f
        glossPath.reset()
        glossPath.moveTo(il + itip, it + 1f * d)
        glossPath.lineTo(ir - itip, it + 1f * d)
        glossPath.lineTo(ir - itip * 0.25f, my)
        glossPath.lineTo(il + itip * 0.25f, my)
        glossPath.close()

        innerTopEdge.reset()
        innerTopEdge.moveTo(il + itip + 2f * d, it + 1.2f * d)
        innerTopEdge.lineTo(ir - itip - 2f * d, it + 1.2f * d)

        innerBotEdge.reset()
        innerBotEdge.moveTo(il + itip + 2f * d, ib - 1.2f * d)
        innerBotEdge.lineTo(ir - itip - 2f * d, ib - 1.2f * d)

        if (isStop) {
            outerFill.shader = LinearGradient(
                l, t, l, b,
                intArrayOf(Color.parseColor("#73203B"), Color.parseColor("#2A0C24"), Color.parseColor("#180614")),
                null, Shader.TileMode.CLAMP
            )
            outerStroke.shader = LinearGradient(
                l, t, r, b,
                intArrayOf(Color.parseColor("#FFB8C6"), Color.parseColor("#7CEBFF"), Color.parseColor("#FF85A1")),
                null, Shader.TileMode.CLAMP
            )
            innerFill.shader = LinearGradient(
                il, it, il, ib,
                intArrayOf(Color.parseColor("#FF4D64"), Color.parseColor("#E31635"), Color.parseColor("#9C071E")),
                null, Shader.TileMode.CLAMP
            )
            centerBloom.shader = RadialGradient(
                (il + ir) / 2f, it + (ib - it) * 0.32f, w * 0.48f,
                Neon.alpha(Color.parseColor("#FF8FA0"), 115), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            innerStroke.shader = LinearGradient(
                il, it, il, ib,
                Color.parseColor("#FFD6DC"), Color.parseColor("#7A071A"), Shader.TileMode.CLAMP
            )
        } else {
            outerFill.shader = LinearGradient(
                l, t, l, b,
                intArrayOf(Color.parseColor("#184E77"), Color.parseColor("#0B2042"), Color.parseColor("#071229")),
                null, Shader.TileMode.CLAMP
            )
            outerStroke.shader = LinearGradient(
                l, t, r, b,
                intArrayOf(Color.parseColor("#BDFBFF"), Neon.CYAN, Neon.VIOLET),
                null, Shader.TileMode.CLAMP
            )
            innerFill.shader = LinearGradient(
                il, it, il, ib,
                intArrayOf(Color.parseColor("#1CEEFF"), Color.parseColor("#1684FA"), Color.parseColor("#0E44B8")),
                null, Shader.TileMode.CLAMP
            )
            centerBloom.shader = RadialGradient(
                (il + ir) / 2f, it + (ib - it) * 0.30f, w * 0.48f,
                Neon.alpha(Color.parseColor("#A5F9FF"), 120), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            innerStroke.shader = LinearGradient(
                il, it, il, ib,
                Color.parseColor("#E0FEFF"), Color.parseColor("#0A2E7A"), Shader.TileMode.CLAMP
            )
        }

        glossPaint.shader = LinearGradient(
            il, it, il, my,
            Neon.alpha(Color.WHITE, 92), Neon.alpha(Color.WHITE, 6), Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (outerPath.isEmpty) return
        val gColor = if (isStop) Color.parseColor("#FF2A47") else Neon.CYAN

        // Drop shadow + layered outer neon bloom
        canvas.drawPath(shadowPath, shadowPaint)
        glowPaint.strokeWidth = 11f * d
        glowPaint.color = Neon.alpha(gColor, 28)
        canvas.drawPath(outerPath, glowPaint)
        glowPaint.strokeWidth = 6f * d
        glowPaint.color = Neon.alpha(gColor, 64)
        canvas.drawPath(outerPath, glowPaint)
        glowPaint.strokeWidth = 2.8f * d
        glowPaint.color = Neon.alpha(gColor, 115)
        canvas.drawPath(outerPath, glowPaint)

        // Outer metallic bevel bezel
        canvas.drawPath(outerPath, outerFill)
        canvas.drawPath(outerPath, outerStroke)

        // Raised inner 3D body + radial center glow + gloss band + top/bottom bevel rims
        canvas.drawPath(innerPath, innerFill)
        canvas.save()
        canvas.clipPath(innerPath)
        canvas.drawPath(innerPath, centerBloom)
        canvas.drawPath(glossPath, glossPaint)
        canvas.restore()
        canvas.drawPath(innerTopEdge, embossTop)
        canvas.drawPath(innerBotEdge, embossBot)
        canvas.drawPath(innerPath, innerStroke)
    }
}

/** Kapsul bulat 3D embossed dengan glow neon + glass sheen atas (Status RUNNING/STOPPED & tombol Switch). */
class PillGlowDrawable(
    ctx: Context,
    private val accent: Int,
    private val fillTop: Int,
    private val fillBottom: Int = fillTop,
    private val glowAlpha: Int = 80
) : FxDrawable() {
    private val d = density(ctx)
    private val rect = RectF()
    private val shadowRect = RectF()
    private val sheenRect = RectF()
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neon.alpha(Color.BLACK, 115)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.3f * d
    }
    private val innerRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * d
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun onBoundsChange(bounds: Rect) {
        val inset = 3.5f * d
        rect.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset)
        if (rect.width() <= 0f || rect.height() <= 0f) return
        shadowRect.set(rect.left, rect.top + 2.5f * d, rect.right, rect.bottom + 2.8f * d)
        sheenRect.set(rect.left + 2f * d, rect.top + 1.5f * d, rect.right - 2f * d, rect.centerY())

        fillPaint.shader = LinearGradient(rect.left, rect.top, rect.left, rect.bottom, fillTop, fillBottom, Shader.TileMode.CLAMP)
        sheenPaint.shader = LinearGradient(
            sheenRect.left, sheenRect.top, sheenRect.left, sheenRect.bottom,
            Neon.alpha(Color.WHITE, 64), Neon.alpha(Color.WHITE, 4), Shader.TileMode.CLAMP
        )
        strokePaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            Neon.alpha(Color.WHITE, 170), Neon.alpha(accent, 195), Shader.TileMode.CLAMP
        )
        innerRim.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            Neon.alpha(Color.WHITE, 95), Neon.alpha(Color.BLACK, 120), Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (rect.isEmpty) return
        val r = rect.height() / 2f
        canvas.drawRoundRect(shadowRect, r, r, shadowPaint)
        if (glowAlpha > 0) {
            glowPaint.strokeWidth = 6.5f * d
            glowPaint.color = Neon.alpha(accent, (glowAlpha * 0.24f).toInt())
            canvas.drawRoundRect(rect, r, r, glowPaint)
            glowPaint.strokeWidth = 3.2f * d
            glowPaint.color = Neon.alpha(accent, (glowAlpha * 0.55f).toInt())
            canvas.drawRoundRect(rect, r, r, glowPaint)
        }
        canvas.drawRoundRect(rect, r, r, fillPaint)
        canvas.drawRoundRect(sheenRect, r * 0.7f, r * 0.7f, sheenPaint)
        canvas.drawRoundRect(
            rect.left + 1.2f * d, rect.top + 1.2f * d, rect.right - 1.2f * d, rect.bottom - 1.2f * d,
            (r - 1.2f * d).coerceAtLeast(1f), (r - 1.2f * d).coerceAtLeast(1f), innerRim
        )
        canvas.drawRoundRect(rect, r, r, strokePaint)
    }
}

/** Logo "N" ribbon 3D emboss miring dengan gradien cyan-biru-violet-magenta, bevel putih, dan shadow. */
class NeonLogoDrawable : FxDrawable() {
    private val leftBar = Path()
    private val rightBar = Path()
    private val diagBar = Path()
    private val shadowPath = Path()

    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shadowP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neon.alpha(Color.BLACK, 130)
    }
    private val leftFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rightFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val diagFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        color = Neon.alpha(Color.WHITE, 175)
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

        shadowPath.reset()
        shadowPath.addPath(leftBar)
        shadowPath.addPath(rightBar)
        shadowPath.addPath(diagBar)
        shadowPath.offset(0f, h * 0.055f)

        glowP.shader = RadialGradient(
            bounds.exactCenterX(), bounds.exactCenterY(), w * 0.58f,
            Neon.alpha(Neon.CYAN, 115), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        leftFill.shader = LinearGradient(
            x(0.14f), y(0.14f), x(0.35f), y(0.86f),
            Color.parseColor("#54FAFF"), Color.parseColor("#136AE8"), Shader.TileMode.CLAMP
        )
        rightFill.shader = LinearGradient(
            x(0.60f), y(0.14f), x(0.86f), y(0.86f),
            Color.parseColor("#6D8BFF"), Color.parseColor("#B53DFF"), Shader.TileMode.CLAMP
        )
        diagFill.shader = LinearGradient(
            x(0.24f), y(0.14f), x(0.76f), y(0.86f),
            intArrayOf(Color.parseColor("#9CFBFF"), Color.parseColor("#4B7BFF"), Color.parseColor("#D946EF")),
            null, Shader.TileMode.CLAMP
        )
        rim.strokeWidth = (w * 0.022f).coerceAtLeast(1.1f)
    }

    override fun draw(canvas: Canvas) {
        if (leftBar.isEmpty) return
        canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), bounds.width() * 0.56f, glowP)
        canvas.drawPath(shadowPath, shadowP)
        canvas.drawPath(leftBar, leftFill)
        canvas.drawPath(rightBar, rightFill)
        canvas.drawPath(diagBar, diagFill)
        canvas.drawPath(diagBar, rim)
    }
}

/** Ikon kubus 3D isometrik emboss dengan drop shadow, 3 sisi nyata (cyan / biru / ungu), dan specular highlight. */
class HexIconDrawable : FxDrawable() {
    private val topFace = Path()
    private val leftFace = Path()
    private val rightFace = Path()
    private val outline = Path()
    private val shadow = Path()
    private val topPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neon.alpha(Color.BLACK, 130)
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private var cx = 0f
    private var cy = 0f
    private val vx = FloatArray(6)
    private val vy = FloatArray(6)

    override fun onBoundsChange(bounds: Rect) {
        cx = bounds.exactCenterX()
        cy = bounds.exactCenterY()
        val r = minOf(bounds.width(), bounds.height()) * 0.44f
        for (i in 0 until 6) {
            val a = Math.toRadians((-90 + 60 * i).toDouble())
            vx[i] = cx + (r * Math.cos(a)).toFloat()
            vy[i] = cy + (r * Math.sin(a)).toFloat()
        }

        outline.reset()
        outline.moveTo(vx[0], vy[0])
        for (i in 1 until 6) outline.lineTo(vx[i], vy[i])
        outline.close()

        shadow.reset()
        shadow.addPath(outline)
        shadow.offset(0f, r * 0.14f)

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
            Color.parseColor("#8CFBFF"), Color.parseColor("#2AA8FF"), Shader.TileMode.CLAMP
        )
        leftPaint.shader = LinearGradient(
            vx[5], vy[5], vx[3], vy[3],
            Color.parseColor("#3B82F6"), Color.parseColor("#1D2D8A"), Shader.TileMode.CLAMP
        )
        rightPaint.shader = LinearGradient(
            cx, cy, vx[2], vy[2],
            Color.parseColor("#A855F7"), Color.parseColor("#5B21B6"), Shader.TileMode.CLAMP
        )
        glowPaint.shader = RadialGradient(
            cx, cy, r * 1.32f,
            Neon.alpha(Neon.CYAN, 95), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        line.strokeWidth = (r * 0.065f).coerceAtLeast(1f)
    }

    override fun draw(canvas: Canvas) {
        if (outline.isEmpty) return
        canvas.drawCircle(cx, cy, minOf(bounds.width(), bounds.height()) * 0.5f, glowPaint)
        canvas.drawPath(shadow, shadowPaint)
        canvas.drawPath(leftFace, leftPaint)
        canvas.drawPath(rightFace, rightPaint)
        canvas.drawPath(topFace, topPaint)
        // Specular Y-edge highlight inside the cube
        line.color = Neon.alpha(Color.WHITE, 190)
        canvas.drawLine(cx, cy, vx[1], vy[1], line)
        canvas.drawLine(cx, cy, vx[5], vy[5], line)
        line.color = Neon.alpha(Color.WHITE, 130)
        canvas.drawLine(cx, cy, vx[3], vy[3], line)
        line.color = Neon.alpha(Color.parseColor("#9CF8FF"), 185)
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
            Color.parseColor("#54D2FF"), Color.parseColor("#132952"), Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, topPaint)

        val units = 6
        val startY = y0 + topDrop * 1.15f
        val availH = h - topDrop * 1.4f
        val gap = 2.4f * d
        val uh = (availH - gap * (units - 1)) / units

        for (i in 0 until units) {
            val fade = (1f - i * 0.145f).coerceAtLeast(0.16f)
            val a = (240 * fade).toInt()
            val uy = startY + i * (uh + gap)

            path.reset()
            path.moveTo(x0, uy + 4f * d)
            path.lineTo(split, uy - 2f * d)
            path.lineTo(split, uy + uh - 2f * d)
            path.lineTo(x0, uy + uh + 4f * d)
            path.close()
            bodyPaint.shader = LinearGradient(
                x0, uy, split, uy + uh,
                Neon.alpha(Color.parseColor("#1E3E78"), a),
                Neon.alpha(Color.parseColor("#0A1530"), a),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, bodyPaint)
            linePaint.color = Neon.alpha(Neon.CYAN, (135 * fade).toInt())
            canvas.drawPath(path, linePaint)

            path.reset()
            path.moveTo(split, uy - 2f * d)
            path.lineTo(x0 + w, uy + 3f * d)
            path.lineTo(x0 + w, uy + uh + 3f * d)
            path.lineTo(split, uy + uh - 2f * d)
            path.close()
            sidePaint.color = Neon.alpha(Color.parseColor("#060E22"), a)
            canvas.drawPath(path, sidePaint)
            linePaint.color = Neon.alpha(Neon.BLUE, (95 * fade).toInt())
            canvas.drawPath(path, linePaint)

            val midY = uy + uh * 0.5f + 0.8f * d
            val lx1 = split - 12f * d
            val lx2 = split - 6.5f * d
            for (lx in floatArrayOf(lx1, lx2)) {
                ledPaint.color = Neon.alpha(Neon.CYAN, (85 * fade).toInt())
                canvas.drawCircle(lx, midY, 3.4f * d, ledPaint)
                ledPaint.color = Neon.alpha(Color.parseColor("#9CFBFF"), (255 * fade).toInt())
                canvas.drawCircle(lx, midY, 1.4f * d, ledPaint)
            }
        }
    }
}

/** 3 garis miring tebal cyan menyala untuk judul Services. */
class SlashAccentDrawable(ctx: Context) : FxDrawable() {
    private val d = density(ctx)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * d
    }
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
            Color.parseColor("#7CF8FF"), Neon.BLUE, Shader.TileMode.CLAMP
        )
        glow.color = Neon.alpha(Neon.CYAN, 65)

        for (i in 0 until 3) {
            val sx = b.left + i * step
            path.reset()
            path.moveTo(sx + skew, b.top.toFloat())
            path.lineTo(sx + skew + barW, b.top.toFloat())
            path.lineTo(sx + barW, b.bottom.toFloat())
            path.lineTo(sx, b.bottom.toFloat())
            path.close()
            canvas.drawPath(path, glow)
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
        p.color = Neon.alpha(tint, 45)
        canvas.drawCircle(cx, cy, 6.5f * d, p)
        p.color = Neon.alpha(tint, 110)
        canvas.drawCircle(cx, cy, 4.7f * d, p)
        p.color = tint
        canvas.drawCircle(cx, cy, 3.2f * d, p)
        p.color = Neon.alpha(Color.WHITE, 190)
        canvas.drawCircle(cx - 0.6f * d, cy - 0.6f * d, 1.15f * d, p)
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

/** Ikon vektor tajam bergaya duotone/neon dengan soft ambient glow (viewBox 24x24). */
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
        color = Neon.alpha(tint, 80)
    }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = tint
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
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

        // Subtle radial glow behind featured icons
        if (type == Ico.GLOBE || type == Ico.SHIELD || type == Ico.DB || type == Ico.BOLT) {
            glow.shader = RadialGradient(12f, 12f, 11.5f, Neon.alpha(tint, 65), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.drawCircle(12f, 12f, 11.5f, glow)
        }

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
                canvas.drawLine(4f, 8.5f, 19f, 8.5f, stroke)
                canvas.drawLine(15.5f, 5f, 19.5f, 8.5f, stroke)
                canvas.drawLine(15.5f, 12f, 19.5f, 8.5f, stroke)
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
