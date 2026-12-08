package id.nufat.nuphpserve

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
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
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View

/** Gaya tombol bertema neon. */
enum class Kind { PRIMARY, SECONDARY, SUCCESS, NEUTRAL, DANGER, STOP }

fun Context.px(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

/** Palet + pembuat drawable untuk tema "neon / cyber". */
object Neon {
    val CYAN = Color.parseColor("#00F0FF")
    val BLUE = Color.parseColor("#38A1FF")
    val VIOLET = Color.parseColor("#A855F7")
    val MAGENTA = Color.parseColor("#D946EF")
    val GREEN = Color.parseColor("#34F599")
    val RED = Color.parseColor("#FF4B64")
    val AMBER = Color.parseColor("#FBBF24")

    val TEXT = Color.parseColor("#EEF4FF")
    val MUTED = Color.parseColor("#8A9BBE")
    val DIM = Color.parseColor("#546485")

    val BG = Color.parseColor("#030612")
    val SURFACE = Color.parseColor("#0C1734")
    val SURFACE_DEEP = Color.parseColor("#070D21")

    fun alpha(c: Int, a: Int): Int = Color.argb(a.coerceIn(0, 255), Color.red(c), Color.green(c), Color.blue(c))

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
        setColor(alpha(SURFACE_DEEP, 235))
        cornerRadius = ctx.px(radiusDp).toFloat()
        setStroke(ctx.px(1), alpha(BLUE, 56))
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

    /** Kartu utama & services ber-chamfer 4 sudut dengan gradien kaca emboss + glow neon + aksen sudut. */
    fun card(ctx: Context, active: Boolean, radiusDp: Int = 18): Drawable =
        if (active) {
            ChamferDrawable(
                ctx, 18f, true, alpha(CYAN, 235), alpha(BLUE, 210),
                alpha(Color.parseColor("#132656"), 238), alpha(Color.parseColor("#060D21"), 246),
                glow = BLUE, glowAlpha = 105, strokeDp = 1.35f, cornerAccent = true,
                emboss = true, glassSheen = true
            )
        } else {
            ChamferDrawable(
                ctx, 16f, true, alpha(CYAN, 205), alpha(VIOLET, 220),
                alpha(Color.parseColor("#10204A"), 234), alpha(Color.parseColor("#060C1E"), 244),
                glow = VIOLET, glowAlpha = 74, strokeDp = 1.25f, cornerAccent = true,
                emboss = true, glassSheen = true
            )
        }

    /** Kartu daftar project: warna emerald-teal menyala untuk project aktif, dark slate untuk project idle. */
    fun projectCard(ctx: Context, active: Boolean): Drawable =
        if (active) {
            ChamferDrawable(
                ctx, 16f, true, alpha(GREEN, 240), alpha(CYAN, 215),
                alpha(Color.parseColor("#0E453B"), 240), alpha(Color.parseColor("#061B24"), 248),
                glow = GREEN, glowAlpha = 105, strokeDp = 1.45f, cornerAccent = true,
                emboss = true, glassSheen = true
            )
        } else {
            ChamferDrawable(
                ctx, 14f, true, alpha(BLUE, 105), alpha(VIOLET, 80),
                alpha(Color.parseColor("#0B142C"), 232), alpha(Color.parseColor("#050A18"), 244),
                glow = BLUE, glowAlpha = 24, strokeDp = 1.1f, cornerAccent = false,
                emboss = true, glassSheen = true
            )
        }

    /** Isi transparan + garis tepi warna dengan sudut terpotong, emboss, dan glow. */
    fun chamferGhost(
        ctx: Context, color: Int, cutDp: Float, allCorners: Boolean = true,
        fillA: Int = 34, strokeA: Int = 175, glowA: Int = 55
    ): Drawable = ChamferDrawable(
        ctx, cutDp, allCorners, alpha(color, strokeA), alpha(color, (strokeA * 0.55f).toInt()),
        alpha(color, fillA), alpha(Color.parseColor("#050A1A"), 238),
        glow = color, glowAlpha = glowA, emboss = true, glassSheen = true
    )

    /** Kapsul status RUNNING / STOPPED. */
    fun statusPill(ctx: Context, running: Boolean): Drawable {
        val c = if (running) GREEN else RED
        val fTop = if (running) alpha(Color.parseColor("#0B3B28"), 225) else alpha(Color.parseColor("#3B0E1A"), 225)
        val fBot = if (running) alpha(Color.parseColor("#062118"), 235) else alpha(Color.parseColor("#210811"), 235)
        return PillGlowDrawable(ctx, c, fTop, fBot, glowAlpha = 95)
    }

    /** Kapsul tombol Switch biru-cyan. */
    fun switchPill(ctx: Context): Drawable {
        val content = PillGlowDrawable(
            ctx, BLUE,
            alpha(Color.parseColor("#112E63"), 235),
            alpha(Color.parseColor("#091B3D"), 245),
            glowAlpha = 80
        )
        return ripple(ctx, content, 20, alpha(CYAN, 70))
    }

    /** Tombol aksi pada baris Services (Open, Admin, Test) — model kapsul 3D glowing. */
    fun serviceAction(ctx: Context, accent: Int): Drawable {
        val fillTop = if (accent == VIOLET) alpha(Color.parseColor("#321D70"), 240) else alpha(Color.parseColor("#133A7D"), 240)
        val fillBot = if (accent == VIOLET) alpha(Color.parseColor("#140B34"), 248) else alpha(Color.parseColor("#071533"), 248)
        val content = PillGlowDrawable(ctx, accent, fillTop, fillBot, glowAlpha = 82)
        return ripple(ctx, content, 999, alpha(accent, 80))
    }

    /** Quick pill Home (Web, Auth, DB, WS) — model kapsul 3D glowing sesuai warna aksen. */
    fun quickPill(ctx: Context, accent: Int): Drawable {
        val (fillTop, fillBot) = when (accent) {
            AMBER -> alpha(Color.parseColor("#3D2B0D"), 238) to alpha(Color.parseColor("#1B1206"), 248)
            VIOLET -> alpha(Color.parseColor("#2B175E"), 238) to alpha(Color.parseColor("#110A2B"), 248)
            GREEN -> alpha(Color.parseColor("#0C3D2D"), 238) to alpha(Color.parseColor("#051C16"), 248)
            else -> alpha(Color.parseColor("#0D3366"), 238) to alpha(Color.parseColor("#061630"), 248)
        }
        val content = PillGlowDrawable(ctx, accent, fillTop, fillBot, glowAlpha = 76)
        return ripple(ctx, content, 999, alpha(accent, 75))
    }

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

    /** Background + warna teks untuk satu gaya tombol (model kapsul 3D glowing seperti pill RUNNING). */
    fun button(ctx: Context, kind: Kind, radiusDp: Int): Pair<Drawable, Int> {
        val content: Drawable
        val fg: Int
        when (kind) {
            Kind.PRIMARY -> {
                content = PillGlowDrawable(
                    ctx, CYAN,
                    Color.parseColor("#00C8F5"), Color.parseColor("#1358D4"),
                    glowAlpha = 110
                )
                fg = Color.WHITE
            }
            Kind.STOP -> {
                content = HeroButtonDrawable(ctx, isStop = true)
                fg = Color.WHITE
            }
            Kind.SECONDARY -> {
                content = PillGlowDrawable(
                    ctx, BLUE,
                    alpha(Color.parseColor("#143A7D"), 238),
                    alpha(Color.parseColor("#08193B"), 248),
                    glowAlpha = 82
                )
                fg = Color.WHITE
            }
            Kind.SUCCESS -> {
                content = PillGlowDrawable(
                    ctx, GREEN,
                    alpha(Color.parseColor("#0D4A36"), 238),
                    alpha(Color.parseColor("#062319"), 248),
                    glowAlpha = 88
                )
                fg = GREEN
            }
            Kind.DANGER -> {
                content = PillGlowDrawable(
                    ctx, RED,
                    alpha(Color.parseColor("#541326"), 238),
                    alpha(Color.parseColor("#260813"), 248),
                    glowAlpha = 82
                )
                fg = Color.parseColor("#FF7A90")
            }
            Kind.NEUTRAL -> {
                content = PillGlowDrawable(
                    ctx, Color.parseColor("#8CA6D9"),
                    alpha(Color.parseColor("#1B2B4F"), 232),
                    alpha(Color.parseColor("#0C1429"), 246),
                    glowAlpha = 45
                )
                fg = TEXT
            }
        }
        val rip = if (kind == Kind.PRIMARY || kind == Kind.STOP) alpha(Color.WHITE, 90) else alpha(fg, 70)
        val ripRad = if (kind == Kind.STOP) radiusDp else 999
        return Pair(ripple(ctx, content, ripRad, rip), fg)
    }

    /** Garis tipis gradien neon (pemisah header). */
    fun hairline(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.LEFT_RIGHT,
        intArrayOf(alpha(BLUE, 40), alpha(CYAN, 190), alpha(VIOLET, 130), alpha(BLUE, 35))
    )
}

/** Latar cyber-futuristik modern: ruang gelap + ambient radial glows + streak neon diagonal + subtle dot-grid. */
class GridBackground(private val density: Float) : Drawable() {
    private val step = 28f * density
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Neon.alpha(Neon.BLUE, 28)
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val streakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var glowTopCenter: RadialGradient? = null
    private var glowMidLeft: RadialGradient? = null
    private var glowMidRight: RadialGradient? = null
    private var glowBotLeft: RadialGradient? = null
    private var glowBotRight: RadialGradient? = null
    private val streakLeft = Path()
    private val streakRight = Path()

    override fun onBoundsChange(bounds: Rect) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) {
            glowTopCenter = null
            return
        }
        glowTopCenter = RadialGradient(
            w * 0.50f, h * 0.14f, w * 0.88f,
            Neon.alpha(Color.parseColor("#0F4FA8"), 102), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        glowMidLeft = RadialGradient(
            0f, h * 0.26f, w * 0.72f,
            Neon.alpha(Neon.VIOLET, 76), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        glowMidRight = RadialGradient(
            w, h * 0.28f, w * 0.78f,
            Neon.alpha(Neon.CYAN, 94), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        glowBotLeft = RadialGradient(
            w * 0.08f, h * 0.88f, w * 0.75f,
            Neon.alpha(Neon.CYAN, 84), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )
        glowBotRight = RadialGradient(
            w * 0.94f, h * 0.86f, w * 0.75f,
            Neon.alpha(Neon.MAGENTA, 78), Color.TRANSPARENT, Shader.TileMode.CLAMP
        )

        streakLeft.reset()
        streakLeft.moveTo(0f, h * 0.80f)
        streakLeft.lineTo(w * 0.22f, h * 0.93f)
        streakLeft.lineTo(w * 0.16f, h * 0.96f)
        streakLeft.lineTo(0f, h * 0.86f)
        streakLeft.close()

        streakRight.reset()
        streakRight.moveTo(w, h * 0.79f)
        streakRight.lineTo(w * 0.82f, h * 0.93f)
        streakRight.lineTo(w * 0.88f, h * 0.96f)
        streakRight.lineTo(w, h * 0.85f)
        streakRight.close()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.drawColor(Neon.BG)
        glowTopCenter?.let { glowPaint.shader = it; canvas.drawRect(b, glowPaint) }
        glowMidLeft?.let { glowPaint.shader = it; canvas.drawRect(b, glowPaint) }
        glowMidRight?.let { glowPaint.shader = it; canvas.drawRect(b, glowPaint) }
        glowBotLeft?.let { glowPaint.shader = it; canvas.drawRect(b, glowPaint) }
        glowBotRight?.let { glowPaint.shader = it; canvas.drawRect(b, glowPaint) }

        if (!streakLeft.isEmpty) {
            streakPaint.shader = LinearGradient(
                0f, b.height() * 0.80f, b.width() * 0.22f, b.height() * 0.95f,
                Neon.alpha(Neon.CYAN, 118), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            canvas.drawPath(streakLeft, streakPaint)
        }
        if (!streakRight.isEmpty) {
            streakPaint.shader = LinearGradient(
                b.width().toFloat(), b.height() * 0.79f, b.width() * 0.82f, b.height() * 0.95f,
                Neon.alpha(Neon.MAGENTA, 122), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            canvas.drawPath(streakRight, streakPaint)
        }

        // Subtle modern dot-matrix mesh
        val dotR = 0.85f * density
        var y = b.top.toFloat() + step * 0.5f
        while (y < b.bottom) {
            var x = b.left.toFloat() + step * 0.5f
            while (x < b.right) {
                canvas.drawCircle(x, y, dotR, dotPaint)
                x += step
            }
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
