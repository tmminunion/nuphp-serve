package id.nufat.nuphpserve

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View

/** Gaya tombol bertema neon. */
enum class Kind { PRIMARY, SECONDARY, SUCCESS, NEUTRAL, DANGER, STOP }

fun Context.px(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

/** Palet + pembuat drawable untuk tema "neon / cyber". */
object Neon {
    val CYAN = Color.parseColor("#00F2FE")
    val BLUE = Color.parseColor("#4FACFE")
    val VIOLET = Color.parseColor("#A78BFA")
    val GREEN = Color.parseColor("#34D399")
    val RED = Color.parseColor("#FB7185")
    val AMBER = Color.parseColor("#FBBF24")

    val TEXT = Color.parseColor("#E6EDF7")
    val MUTED = Color.parseColor("#7C8BA8")
    val DIM = Color.parseColor("#4A5876")

    val BG = Color.parseColor("#05070F")
    val SURFACE = Color.parseColor("#0D1428")
    val SURFACE_DEEP = Color.parseColor("#070B19")

    fun alpha(c: Int, a: Int): Int = Color.argb(a, Color.red(c), Color.green(c), Color.blue(c))

    fun oval(color: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    /** Isi transparan tipis + garis tepi warna (gaya "ghost"). */
    fun ghost(ctx: Context, color: Int, radiusDp: Int, fillA: Int, strokeA: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(alpha(color, fillA))
            cornerRadius = ctx.px(radiusDp).toFloat()
            setStroke(ctx.px(1), alpha(color, strokeA))
        }

    /** Panel gelap tertanam (input, terminal, baris layanan). */
    fun panel(ctx: Context, radiusDp: Int = 12): GradientDrawable = GradientDrawable().apply {
        setColor(alpha(SURFACE_DEEP, 240))
        cornerRadius = ctx.px(radiusDp).toFloat()
        setStroke(ctx.px(1), alpha(BLUE, 46))
    }

    /** Kartu kaca dengan garis tepi gradien. */
    fun gradientBorder(
        ctx: Context,
        radiusDp: Int,
        from: Int,
        to: Int,
        fill: Int,
        fillAlpha: Int = 240
    ): Drawable {
        val b = ctx.px(1)
        val r = ctx.px(radiusDp).toFloat()
        val outer = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(from, to)).apply {
            cornerRadius = r
        }
        val inner = GradientDrawable().apply {
            setColor(alpha(fill, fillAlpha))
            cornerRadius = (r - b).coerceAtLeast(0f)
        }
        return LayerDrawable(arrayOf<Drawable>(outer, inner)).apply {
            setLayerInset(1, b, b, b, b)
        }
    }

    fun card(ctx: Context, active: Boolean, radiusDp: Int = 18): Drawable =
        if (active) {
            ChamferDrawable(
                ctx, 22f, false, alpha(CYAN, 230), alpha(VIOLET, 170),
                alpha(SURFACE, 244), glow = CYAN, glowAlpha = 70
            )
        } else {
            ChamferDrawable(
                ctx, 18f, false, alpha(BLUE, 130), alpha(VIOLET, 60),
                alpha(SURFACE, 240), glow = BLUE, glowAlpha = 30
            )
        }

    /** Isi transparan + garis tepi warna dengan sudut terpotong dan glow tipis. */
    fun chamferGhost(
        ctx: Context, color: Int, cutDp: Float, allCorners: Boolean = true,
        fillA: Int = 28, strokeA: Int = 150, glowA: Int = 40
    ): Drawable = ChamferDrawable(
        ctx, cutDp, allCorners, alpha(color, strokeA), alpha(color, strokeA / 2),
        alpha(color, fillA), glow = color, glowAlpha = glowA
    )

    fun ripple(ctx: Context, content: Drawable, radiusDp: Int, color: Int, cutDp: Float = 0f): Drawable {
        val mask: Drawable = if (cutDp > 0f) {
            ChamferDrawable(ctx, cutDp, true, Color.WHITE, Color.WHITE, Color.WHITE)
        } else {
            GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = ctx.px(radiusDp).toFloat()
            }
        }
        return RippleDrawable(ColorStateList.valueOf(color), content, mask)
    }

    /** Background + warna teks untuk satu gaya tombol. */
    fun button(ctx: Context, kind: Kind, radiusDp: Int): Pair<Drawable, Int> {
        val big = kind == Kind.PRIMARY || kind == Kind.STOP
        val cut = if (big) 16f else (radiusDp * 0.55f).coerceAtLeast(5f)
        val content: Drawable
        val fg: Int
        when (kind) {
            Kind.PRIMARY -> {
                content = ChamferDrawable(
                    ctx, cut, true, alpha(Color.WHITE, 200), alpha(CYAN, 140),
                    CYAN, BLUE, glow = CYAN, glowAlpha = 110
                )
                fg = Color.parseColor("#02131A")
            }
            Kind.STOP -> {
                content = ChamferDrawable(
                    ctx, cut, true, Color.parseColor("#FFC2C9"), Color.parseColor("#FF5C70"),
                    Color.parseColor("#FF4B5C"), Color.parseColor("#C8102E"),
                    glow = Color.parseColor("#FF3B4E"), glowAlpha = 130
                )
                fg = Color.WHITE
            }
            Kind.SECONDARY -> {
                content = chamferGhost(ctx, CYAN, cut, false, 28, 170, 36); fg = CYAN
            }
            Kind.SUCCESS -> {
                content = chamferGhost(ctx, GREEN, cut, false, 30, 170, 36); fg = GREEN
            }
            Kind.DANGER -> {
                content = chamferGhost(ctx, RED, cut, false, 26, 160, 36); fg = RED
            }
            Kind.NEUTRAL -> {
                content = chamferGhost(ctx, Color.WHITE, cut, false, 14, 60, 0); fg = TEXT
            }
        }
        val rip = if (big) alpha(Color.WHITE, 90) else alpha(fg, 70)
        return Pair(ripple(ctx, content, radiusDp, rip, cut), fg)
    }

    /** Garis tipis gradien (pemisah). */
    fun hairline(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(alpha(CYAN, 170), alpha(VIOLET, 90), Color.TRANSPARENT)
    )
}

/** Latar: ruang gelap + grid tipis + cahaya cyan (kanan atas) & violet (kiri bawah). */
class GridBackground(density: Float) : Drawable() {
    private val step = 34f * density
    private val gridPaint = Paint().apply {
        strokeWidth = 1f
        color = Neon.alpha(Neon.BLUE, 16)
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var glowA: RadialGradient? = null
    private var glowB: RadialGradient? = null

    override fun onBoundsChange(bounds: Rect) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) {
            glowA = null
            glowB = null
            return
        }
        glowA = RadialGradient(
            w * 0.95f, 0f, w * 0.95f,
            Neon.alpha(Neon.CYAN, 52), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        glowB = RadialGradient(
            0f, h, w * 1.05f,
            Neon.alpha(Neon.VIOLET, 46), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.drawColor(Neon.BG)
        glowA?.let { glowPaint.shader = it; canvas.drawRect(b, glowPaint) }
        glowB?.let { glowPaint.shader = it; canvas.drawRect(b, glowPaint) }
        var x = b.left.toFloat()
        while (x <= b.right) {
            canvas.drawLine(x, b.top.toFloat(), x, b.bottom.toFloat(), gridPaint)
            x += step
        }
        var y = b.top.toFloat()
        while (y <= b.bottom) {
            canvas.drawLine(b.left.toFloat(), y, b.right.toFloat(), y, gridPaint)
            y += step
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/** Saklar neon (pengganti tombol ON/OFF). */
class NeonToggle(ctx: Context) : View(ctx) {
    var onChange: ((Boolean) -> Unit)? = null
    var checked = false
        private set

    private var progress = 0f
    private var anim: ValueAnimator? = null
    private val evaluator = ArgbEvaluator()
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        setOnClickListener {
            setChecked(!checked, true)
            onChange?.invoke(checked)
        }
    }

    fun setChecked(value: Boolean, animate: Boolean = false) {
        checked = value
        anim?.cancel()
        val target = if (value) 1f else 0f
        if (!animate) {
            progress = target
            invalidate()
            return
        }
        anim = ValueAnimator.ofFloat(progress, target).apply {
            duration = 170
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.px(50), context.px(28))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = h / 2f
        rect.set(0f, 0f, w, h)
        trackPaint.color = evaluator.evaluate(
            progress, Neon.alpha(Color.WHITE, 28), Neon.alpha(Neon.CYAN, 120)
        ) as Int
        canvas.drawRoundRect(rect, r, r, trackPaint)

        val pad = context.px(4).toFloat()
        val kr = r - pad
        val cx = pad + kr + (w - 2 * pad - 2 * kr) * progress
        knobPaint.color = evaluator.evaluate(progress, Neon.MUTED, Color.WHITE) as Int
        canvas.drawCircle(cx, r, kr, knobPaint)
    }
}
