package app.linis.cleaner

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View

/** Donut chart of storage use, animated on update. */
class RingView(ctx: Context) : View(ctx) {
    class Seg(val fraction: Float, val color: Int)

    private var segs: List<Seg> = emptyList()
    private var progress = 0f
    private val stroke = ctx.dpf(16f)
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = stroke; color = C.TRACK
    }
    private val seg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.BUTT
    }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = C.TEXT; textAlign = Paint.Align.CENTER; textSize = ctx.dpf(40f); typeface = SANS_BOLD
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = C.MUTED; textAlign = Paint.Align.CENTER; textSize = ctx.dpf(13f); typeface = SANS_MED
    }
    private val rect = RectF()
    var centerTop = ""
    var centerBottom = ""
    var spinning = false
        set(v) { field = v; invalidate() }
    private var spinAngle = 0f

    fun setSegments(s: List<Seg>) {
        segs = s
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900; interpolator = Decel(2f)
            addUpdateListener { progress = it.animatedValue as Float; invalidate() }
        }.start()
    }

    override fun onMeasure(w: Int, h: Int) {
        val size = MeasureSpec.getSize(w).coerceAtMost(context.dp(230))
        setMeasuredDimension(size, size)
    }

    override fun onDraw(c: Canvas) {
        val pad = stroke / 2 + context.dpf(2f)
        rect.set(pad, pad, width - pad, height - pad)
        c.drawArc(rect, 0f, 360f, false, track)
        var start = -90f
        val gap = if (segs.size > 1) 1.5f else 0f
        for (s in segs) {
            val sweep = 360f * s.fraction * progress
            if (sweep > gap) {
                seg.color = s.color
                c.drawArc(rect, start, sweep - gap, false, seg)
            }
            start += sweep
        }
        if (spinning) {
            seg.color = 0x66FFFFFF
            seg.strokeCap = Paint.Cap.ROUND
            c.drawArc(rect, spinAngle, 50f, false, seg)
            seg.strokeCap = Paint.Cap.BUTT
            spinAngle = (spinAngle + 6f) % 360f
            postInvalidateOnAnimation()
        }
        val cy = height / 2f
        c.drawText(centerTop, width / 2f, cy + big.textSize * 0.3f, big)
        c.drawText(centerBottom, width / 2f, cy + big.textSize * 0.3f + context.dpf(24f), small)
    }
}

/** Thin horizontal bar used in the category breakdown. */
class BarView(ctx: Context, private val color: Int, private var fraction: Float) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var anim = 0f
    init {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 700; startDelay = 150; interpolator = Decel()
            addUpdateListener { anim = it.animatedValue as Float; invalidate() }
        }.start()
    }
    override fun onDraw(c: Canvas) {
        val r = height / 2f
        p.color = C.TRACK
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p)
        p.color = color
        val w = (width * fraction * anim).coerceAtLeast(if (fraction > 0) height.toFloat() else 0f)
        c.drawRoundRect(0f, 0f, w, height.toFloat(), r, r, p)
    }
}

/** Round selection indicator. */
class CheckDot(ctx: Context) : View(ctx) {
    var checked = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = ctx.dpf(2f) }
    private val path = Path()
    override fun onDraw(c: Canvas) {
        val r = width / 2f - context.dpf(2f)
        val cx = width / 2f; val cy = height / 2f
        if (checked) {
            p.style = Paint.Style.FILL; p.color = C.ACCENT
            c.drawCircle(cx, cy, r, p)
            p.style = Paint.Style.STROKE; p.color = 0xFF06131A.toInt(); p.strokeWidth = context.dpf(2.4f)
            p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            path.reset()
            path.moveTo(cx - r * 0.45f, cy + r * 0.02f)
            path.lineTo(cx - r * 0.1f, cy + r * 0.38f)
            path.lineTo(cx + r * 0.48f, cy - r * 0.32f)
            c.drawPath(path, p)
        } else {
            p.style = Paint.Style.STROKE; p.color = 0xFF4A5276.toInt(); p.strokeWidth = context.dpf(2f)
            c.drawCircle(cx, cy, r, p)
        }
    }
}

/** Simple line icons drawn in code (no image assets needed). */
class GlyphView(ctx: Context, var kind: String, var tint: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    var bgAlpha = 0x26
    var bitmap: Bitmap? = null
        set(v) { field = v; invalidate() }
    private val bmpRect = RectF()
    private val clip = Path()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val rad = w * 0.28f
        val b = bitmap
        if (b != null) {
            clip.reset(); clip.addRoundRect(0f, 0f, w, h, rad, rad, Path.Direction.CW)
            c.save(); c.clipPath(clip)
            val s = maxOf(w / b.width, h / b.height)
            val bw = b.width * s; val bh = b.height * s
            bmpRect.set((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2)
            c.drawBitmap(b, null, bmpRect, null)
            c.restore()
            if (kind == "video") { // small play badge
                p.style = Paint.Style.FILL; p.color = 0x99000000.toInt()
                c.drawCircle(w / 2, h / 2, w * 0.2f, p)
                p.color = Color.WHITE
                path.reset(); path.moveTo(w * 0.45f, h * 0.4f); path.lineTo(w * 0.58f, h * 0.5f); path.lineTo(w * 0.45f, h * 0.6f); path.close()
                c.drawPath(path, p)
            }
            return
        }
        p.style = Paint.Style.FILL
        p.color = (tint and 0x00FFFFFF) or (bgAlpha shl 24)
        c.drawRoundRect(0f, 0f, w, h, rad, rad, p)
        p.style = Paint.Style.STROKE; p.color = tint; p.strokeWidth = w * 0.065f
        val l = w * 0.28f; val r = w * 0.72f; val t = h * 0.28f; val btm = h * 0.72f
        path.reset()
        when (kind) {
            "image" -> {
                c.drawRoundRect(l, t, r, btm, w * 0.06f, w * 0.06f, p)
                path.moveTo(l, btm - h * 0.08f); path.lineTo(w * 0.43f, h * 0.5f); path.lineTo(w * 0.54f, h * 0.6f)
                path.lineTo(w * 0.61f, h * 0.54f); path.lineTo(r, h * 0.63f)
                c.drawPath(path, p)
                p.style = Paint.Style.FILL; c.drawCircle(w * 0.6f, h * 0.4f, w * 0.045f, p)
            }
            "video" -> {
                c.drawRoundRect(l, t + h * 0.04f, r, btm - h * 0.04f, w * 0.06f, w * 0.06f, p)
                p.style = Paint.Style.FILL
                path.moveTo(w * 0.45f, h * 0.41f); path.lineTo(w * 0.58f, h * 0.5f); path.lineTo(w * 0.45f, h * 0.59f); path.close()
                c.drawPath(path, p)
            }
            "audio" -> {
                c.drawLine(w * 0.58f, t, w * 0.58f, h * 0.64f, p)
                c.drawLine(w * 0.58f, t, r, t + h * 0.08f, p)
                p.style = Paint.Style.FILL; c.drawCircle(w * 0.5f, h * 0.65f, w * 0.085f, p)
            }
            "doc" -> {
                path.moveTo(l + w * 0.04f, t); path.lineTo(w * 0.6f, t); path.lineTo(r - w * 0.04f, t + h * 0.1f)
                path.lineTo(r - w * 0.04f, btm); path.lineTo(l + w * 0.04f, btm); path.close()
                c.drawPath(path, p)
                c.drawLine(w * 0.4f, h * 0.47f, w * 0.6f, h * 0.47f, p)
                c.drawLine(w * 0.4f, h * 0.58f, w * 0.56f, h * 0.58f, p)
            }
            "apk" -> {
                c.drawRoundRect(l, h * 0.38f, r, btm, w * 0.08f, w * 0.08f, p)
                c.drawArc(l + w * 0.03f, h * 0.24f, r - w * 0.03f, h * 0.52f, 180f, 180f, false, p)
                p.style = Paint.Style.FILL
                c.drawCircle(w * 0.42f, h * 0.33f, w * 0.03f, p); c.drawCircle(w * 0.58f, h * 0.33f, w * 0.03f, p)
            }
            "zip" -> {
                c.drawRoundRect(l, t, r, btm, w * 0.06f, w * 0.06f, p)
                for (i in 0..3) c.drawLine(w * 0.47f, t + h * (0.05f + i * 0.08f), w * 0.53f, t + h * (0.05f + i * 0.08f), p)
                c.drawRect(w * 0.45f, h * 0.58f, w * 0.55f, h * 0.66f, p)
            }
            "folder" -> {
                path.moveTo(l, t + h * 0.04f); path.lineTo(w * 0.45f, t + h * 0.04f); path.lineTo(w * 0.5f, t + h * 0.1f)
                path.lineTo(r, t + h * 0.1f); path.lineTo(r, btm - h * 0.04f); path.lineTo(l, btm - h * 0.04f); path.close()
                c.drawPath(path, p)
            }
            "junk" -> { // sparkle broom-ish: trash can
                c.drawLine(l, t + h * 0.06f, r, t + h * 0.06f, p)
                c.drawLine(w * 0.44f, t - h * 0.01f, w * 0.56f, t - h * 0.01f, p)
                path.moveTo(l + w * 0.05f, t + h * 0.06f); path.lineTo(l + w * 0.09f, btm)
                path.lineTo(r - w * 0.09f, btm); path.lineTo(r - w * 0.05f, t + h * 0.06f)
                c.drawPath(path, p)
                c.drawLine(w * 0.46f, h * 0.45f, w * 0.46f, h * 0.62f, p)
                c.drawLine(w * 0.54f, h * 0.45f, w * 0.54f, h * 0.62f, p)
            }
            "copy" -> {
                c.drawRoundRect(l, t, w * 0.6f, h * 0.6f, w * 0.06f, w * 0.06f, p)
                c.drawRoundRect(w * 0.4f, h * 0.4f, r, btm, w * 0.06f, w * 0.06f, p)
            }
            "big" -> {
                c.drawRoundRect(l, t, r, btm, w * 0.06f, w * 0.06f, p)
                c.drawLine(w * 0.5f, h * 0.38f, w * 0.5f, h * 0.62f, p)
                c.drawLine(w * 0.4f, h * 0.52f, w * 0.5f, h * 0.62f, p)
                c.drawLine(w * 0.6f, h * 0.52f, w * 0.5f, h * 0.62f, p)
            }
            "back" -> {
                c.drawLine(w * 0.58f, h * 0.32f, w * 0.4f, h * 0.5f, p)
                c.drawLine(w * 0.4f, h * 0.5f, w * 0.58f, h * 0.68f, p)
            }
            "chev" -> {
                c.drawLine(w * 0.44f, h * 0.36f, w * 0.58f, h * 0.5f, p)
                c.drawLine(w * 0.58f, h * 0.5f, w * 0.44f, h * 0.64f, p)
            }
            "plus" -> {
                c.drawLine(w * 0.5f, h * 0.32f, w * 0.5f, h * 0.68f, p)
                c.drawLine(w * 0.32f, h * 0.5f, w * 0.68f, h * 0.5f, p)
            }
            "gear" -> {
                c.drawCircle(w * 0.5f, h * 0.5f, w * 0.17f, p)
                for (i in 0 until 8) {
                    val a = Math.PI * i / 4
                    val cx = w * 0.5f; val cy = h * 0.5f
                    c.drawLine(cx + (w * 0.2f * Math.cos(a)).toFloat(), cy + (h * 0.2f * Math.sin(a)).toFloat(),
                        cx + (w * 0.27f * Math.cos(a)).toFloat(), cy + (h * 0.27f * Math.sin(a)).toFloat(), p)
                }
                p.style = Paint.Style.FILL; c.drawCircle(w * 0.5f, h * 0.5f, w * 0.06f, p)
            }
            "shield" -> {
                path.moveTo(w * 0.5f, t); path.lineTo(r, t + h * 0.08f); path.lineTo(r, h * 0.5f)
                path.quadTo(r, btm - h * 0.04f, w * 0.5f, btm); path.quadTo(l, btm - h * 0.04f, l, h * 0.5f)
                path.lineTo(l, t + h * 0.08f); path.close()
                c.drawPath(path, p)
            }
            else -> {
                p.style = Paint.Style.FILL
                for (i in 0..2) c.drawCircle(w * (0.38f + i * 0.12f), h * 0.5f, w * 0.035f, p)
            }
        }
    }
}

fun glyphFor(cat: Cat): String = when (cat) {
    Cat.IMAGES -> "image"; Cat.VIDEOS -> "video"; Cat.AUDIO -> "audio"; Cat.DOCS -> "doc"
    Cat.APKS -> "apk"; Cat.ARCHIVES -> "zip"; Cat.OTHER -> "other"
}

/** Draws the pre-generated download QR code (dark modules on a white card with quiet zone). */
class QrView(ctx: android.content.Context) : View(ctx) {
    private val p = Paint().apply { color = 0xFF0E1120.toInt(); isAntiAlias = false }
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    override fun onDraw(c: Canvas) {
        val rows = QrData.ROWS
        val n = rows.size
        val w = width.toFloat()
        c.drawRoundRect(0f, 0f, w, height.toFloat(), w * 0.06f, w * 0.06f, bg)
        val cell = w / (n + 8) // 4-module quiet zone each side
        val off = cell * 4
        for (y in 0 until n) {
            val r = rows[y]
            for (x in 0 until n) if (r[x] == '1') c.drawRect(off + x * cell, off + y * cell, off + (x + 1) * cell + 0.5f, off + (y + 1) * cell + 0.5f, p)
        }
    }
}
