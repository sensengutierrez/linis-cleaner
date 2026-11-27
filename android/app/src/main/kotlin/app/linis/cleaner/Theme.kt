package app.linis.cleaner

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import java.io.File
import java.util.WeakHashMap

/** User look & feel: background, box style and animated border (saved in SharedPreferences). */
object Theme {
    enum class Bg(val label: String) { MIDNIGHT("Midnight"), AURORA("Aurora"), OCEAN("Ocean"), SUNSET("Sunset"), FOREST("Forest"), GALAXY("Galaxy"), PHOTO("Your photo") }
    enum class Box(val label: String, val desc: String) {
        SOLID("Solid", "Classic dark boxes"),
        GLASS("Glass", "See-through boxes with a glossy shine"),
        FROSTED("Frosted", "Light, milky glass"),
        CLEAR("Transparent", "Just an outline, background shows fully"),
        NEON("Neon", "Dark boxes with a glowing green edge"),
    }

    var bg = Bg.MIDNIGHT
    var box = Box.SOLID
    var border = false
    var dim = 45 // % darkening over a photo

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences("look", Context.MODE_PRIVATE)
        bg = Bg.values().firstOrNull { it.name == p.getString("bg", null) } ?: Bg.MIDNIGHT
        box = Box.values().firstOrNull { it.name == p.getString("box", null) } ?: Box.SOLID
        border = p.getBoolean("border", false)
        dim = p.getInt("dim", 45)
        if (bg == Bg.PHOTO && !photoFile(ctx).exists()) bg = Bg.MIDNIGHT
    }

    fun save(ctx: Context) {
        ctx.getSharedPreferences("look", Context.MODE_PRIVATE).edit()
            .putString("bg", bg.name).putString("box", box.name).putBoolean("border", border).putInt("dim", dim).apply()
    }

    fun photoFile(ctx: Context) = File(ctx.filesDir, "background.jpg")

    /** Box (card/row) background for the current style. */
    fun surface(ctx: Context, radius: Float, selected: Boolean = false, style: Box = box): Drawable {
        val sw = ctx.dp(1)
        if (selected) {
            return if (style == Box.SOLID) rounded(0xFF1B2A3A.toInt(), radius, 0xFF2A5A5A.toInt(), sw)
            else rounded(0x552EE6A8, radius, 0xCC2EE6A8.toInt(), sw)
        }
        return when (style) {
            Box.SOLID -> rounded(C.SURFACE, radius, C.STROKE, sw)
            Box.GLASS -> {
                val base = rounded(0x8C141830.toInt(), radius, 0x38FFFFFF, sw)
                val sheen = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0x24FFFFFF, 0x05FFFFFF, 0x00FFFFFF))
                sheen.setCornerRadius(radius)
                LayerDrawable(arrayOf(base, sheen))
            }
            Box.FROSTED -> rounded(0x38D8E0FF, radius, 0x55FFFFFF, sw)
            Box.CLEAR -> rounded(0x14000000, radius, 0x55FFFFFF, sw)
            Box.NEON -> rounded(0xD90A0D1A.toInt(), radius, 0xFF2EE6A8.toInt(), ctx.dp(2))
        }
    }

    /** Info banner background. */
    fun note(ctx: Context, radius: Float): Drawable =
        if (box == Box.SOLID) rounded(0xFF1A2040.toInt(), radius) else rounded(0x66101430, radius, 0x26FFFFFF, ctx.dp(1))

    /** Bottom bars / overlays behind buttons. */
    val scrim: Int get() = if (box == Box.SOLID && bg == Bg.MIDNIGHT) C.BG else 0x990B0E1C.toInt()

    /** Adds the moving rainbow edge to a box when enabled. */
    fun decorate(v: View, radius: Float) {
        v.foreground = if (border) GlowBorder(v.context, radius) else null
    }
}

/** Full-screen background: gradient presets or the user's photo. */
class BgView(ctx: Context, private val fixed: Theme.Bg? = null) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var photo: Bitmap? = null
    private var photoKey = 0L
    private val dst = RectF()

    fun reload() { photo = null; photoKey = 0; invalidate() }

    private fun loadPhoto(): Bitmap? {
        val f = Theme.photoFile(context)
        if (!f.exists()) return null
        if (photo != null && photoKey == f.lastModified()) return photo
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        val target = maxOf(width, height, 800).coerceAtMost(1600)
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= target) s *= 2
        photo = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
        photoKey = f.lastModified()
        return photo
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val bg = fixed ?: Theme.bg
        p.shader = null
        when (bg) {
            Theme.Bg.PHOTO -> {
                val b = loadPhoto()
                if (b != null) {
                    val s = maxOf(w / b.width, h / b.height)
                    val bw = b.width * s; val bh = b.height * s
                    dst.set((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2)
                    c.drawBitmap(b, null, dst, p)
                    val d = if (fixed != null) 30 else Theme.dim
                    c.drawColor(((d * 255 / 100) shl 24) or 0x000000)
                } else c.drawColor(C.BG)
            }
            Theme.Bg.MIDNIGHT -> c.drawColor(C.BG)
            Theme.Bg.AURORA -> { base(c, 0xFF0A0F1E.toInt()); glow(c, w * 0.15f, h * 0.12f, w * 0.9f, 0xAA14B8A6.toInt()); glow(c, w * 0.95f, h * 0.45f, w * 0.9f, 0x998B5CF6.toInt()); glow(c, w * 0.2f, h * 0.95f, w * 0.8f, 0x6622C4E0) }
            Theme.Bg.OCEAN -> { linear(c, 0xFF04172E.toInt(), 0xFF06324A.toInt(), 0xFF041022.toInt()); glow(c, w * 0.8f, h * 0.2f, w, 0x663B82F6) }
            Theme.Bg.SUNSET -> { linear(c, 0xFF2A0F2E.toInt(), 0xFF3B1530.toInt(), 0xFF120A1A.toInt()); glow(c, w * 0.2f, h * 0.15f, w, 0x88F472B6.toInt()); glow(c, w * 0.9f, h * 0.6f, w * 0.8f, 0x66FFB547) }
            Theme.Bg.FOREST -> { linear(c, 0xFF07170F.toInt(), 0xFF0B2A1C.toInt(), 0xFF050E0A.toInt()); glow(c, w * 0.85f, h * 0.15f, w * 0.9f, 0x664ADE80) }
            Theme.Bg.GALAXY -> {
                base(c, 0xFF070816.toInt()); glow(c, w * 0.7f, h * 0.3f, w, 0x777C3AED); glow(c, w * 0.2f, h * 0.75f, w * 0.9f, 0x55EC4899)
                p.shader = null; p.color = 0xCCFFFFFF.toInt()
                val r = java.util.Random(7)
                for (i in 0 until 90) c.drawCircle(r.nextFloat() * w, r.nextFloat() * h, context.dpf(0.4f + r.nextFloat()), p)
            }
        }
    }

    private fun base(c: Canvas, color: Int) = c.drawColor(color)
    private fun linear(c: Canvas, a: Int, b: Int, d: Int) {
        p.shader = LinearGradient(0f, 0f, width * 0.4f, height.toFloat(), intArrayOf(a, b, d), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p); p.shader = null
    }
    private fun glow(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        p.shader = RadialGradient(x, y, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, p); p.shader = null
    }
}

/** Rainbow edge that keeps moving around a box (shared ticker, so many boxes cost one animator). */
class GlowBorder(ctx: Context, private val radius: Float) : Drawable() {
    private val stroke = ctx.dpf(2.2f)
    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke * 3; alpha = 70 }
    private val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke }
    private val rect = RectF()
    private val m = Matrix()
    private var shader: SweepGradient? = null

    companion object {
        private val COLORS = intArrayOf(0xFFFF3D7F.toInt(), 0xFFFFB547.toInt(), 0xFFFFF25C.toInt(), 0xFF4ADE80.toInt(),
            0xFF22D3EE.toInt(), 0xFF3B82F6.toInt(), 0xFFA855F7.toInt(), 0xFFFF3D7F.toInt())
        private val live = WeakHashMap<GlowBorder, Boolean>()
        var angle = 0f
        private val ticker = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 3200; repeatCount = ValueAnimator.INFINITE; interpolator = android.animation.TimeInterpolator { t -> t }
            addUpdateListener { a ->
                angle = a.animatedValue as Float
                for (d in live.keys.toList()) d.invalidateSelf()
            }
        }
        fun ensureRunning() { if (!ticker.isStarted) ticker.start() }
        /** Called when screens are rebuilt: old boxes are gone, so stop animating them. */
        fun reset() { live.clear(); ticker.cancel() }
    }

    init { live[this] = true; ensureRunning() }

    override fun onBoundsChange(b: Rect) {
        shader = SweepGradient(b.exactCenterX(), b.exactCenterY(), COLORS, null)
        lineP.shader = shader; glowP.shader = shader
    }

    override fun draw(c: Canvas) {
        val b = bounds
        val s = shader ?: return
        m.setRotate(angle, b.exactCenterX(), b.exactCenterY())
        s.setLocalMatrix(m)
        val inset = stroke / 2
        rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        c.drawRoundRect(rect, radius, radius, glowP)
        c.drawRoundRect(rect, radius, radius, lineP)
    }

    override fun setAlpha(a: Int) { lineP.alpha = a }
    override fun setColorFilter(cf: ColorFilter?) { lineP.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
