package local.karoo.campy

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import androidx.core.graphics.PathParser

/** A line drawing from Shapes.kt, ready to paint. */
class Drawing(private val layers: List<Shapes.Layer>) {
    private val paths = layers.map { PathParser.createPathFromPathData(it.path).apply { fillType = Path.FillType.EVEN_ODD } }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val stripes = DashPathEffect(floatArrayOf(2f, 11f), 0f)

    /** [colored]: parts to point out, by name, and in which colour. */
    fun draw(c: Canvas, look: Look, colored: Map<String, Tone> = emptyMap()) {
        layers.forEachIndexed { i, layer ->
            val fill = colored[layer.part] ?: layer.fill
            when (layer.kind) {
                Shapes.Kind.SHAPE -> {
                    if (fill != null) { paint.style = Paint.Style.FILL; paint.color = look[fill]; c.drawPath(paths[i], paint) }
                    stroke(c, paths[i], look[layer.line], layer.width)
                }
                Shapes.Kind.TUBE -> {
                    stroke(c, paths[i], look[layer.line], layer.width)
                    if (fill != null) stroke(c, paths[i], look[fill], layer.width - 2 * Shapes.WALL)
                }
                Shapes.Kind.TAPE -> {
                    paint.pathEffect = stripes
                    paint.strokeCap = Paint.Cap.BUTT
                    stroke(c, paths[i], look[layer.line], layer.width)
                    paint.pathEffect = null
                    paint.strokeCap = Paint.Cap.ROUND
                }
            }
        }
    }

    private fun stroke(c: Canvas, path: Path, color: Int, width: Float) {
        paint.style = Paint.Style.STROKE
        paint.color = color
        paint.strokeWidth = width
        c.drawPath(path, paint)
    }

    companion object {
        val LEVER by lazy { Drawing(Shapes.LEVER) }
        val BAR by lazy { Drawing(Shapes.BAR) }
        val REAR by lazy { Drawing(Shapes.REAR) }
        val REAR_X by lazy { Drawing(Shapes.REAR_X) }
        val FRONT by lazy { Drawing(Shapes.FRONT) }
    }
}

/** A picture that doesn't move, painted once and kept: only what moves over it is painted each time. */
private class Still(private val paint: (Canvas) -> Unit) {
    private var kept: Bitmap? = null

    fun draw(c: Canvas, w: Int, h: Int) {
        val b = kept?.takeIf { it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { paint(Canvas(it)); kept = it }
        c.drawBitmap(b, 0f, 0f, null)
    }
}

/** Line icons on a grid of 24 by 24. */
object Icons {
    private const val PAGE = "M7,3H17a2,2 0 0,1 2,2V19a2,2 0 0,1 -2,2H7a2,2 0 0,1 -2,-2V5a2,2 0 0,1 2,-2Z"
    /** The Karoo without its keys: the one meant is drawn beside it. */
    private const val KEYS = "M8,3H16a2,2 0 0,1 2,2V19a2,2 0 0,1 -2,2H8a2,2 0 0,1 -2,-2V5a2,2 0 0,1 2,-2Z"
    private const val LENS = "M10.5,4a6.5,6.5 0 1,0 0,13a6.5,6.5 0 1,0 0,-13ZM15.3,15.3L21,21M7.5,10.5h6"
    private const val BARS = "M4,21v-3M9.3,21v-6M14.6,21v-9M20,21v-12"

    const val BUTTONS = "M12,3a9,9 0 1,0 0,18a9,9 0 1,0 0,-18ZM12,10a2,2 0 1,0 0,4a2,2 0 1,0 0,-4Z"
    const val BIKE = "M6,11.6a4.4,4.4 0 1,0 0,8.8a4.4,4.4 0 1,0 0,-8.8ZM18,11.6a4.4,4.4 0 1,0 0,8.8a4.4,4.4 0 1,0 0,-8.8ZM6,16L9.3,8.5H15.8L11.8,16H6M7.8,5.5h2.8M9.3,8.5L8.2,5.5M18,16L15,5.2h2.6"
    const val GEARS = BARS
    const val CHECKS = "M3.5,6.5l1.7,1.7L8.5,4.5M3.5,12.5l1.7,1.7L8.5,10.5M3.5,18.5l1.7,1.7L8.5,16.5M12.5,6.5H21M12.5,12.5H21M12.5,18.5H21"
    const val BACK = "M14.5,4.5L7,12l7.5,7.5"
    const val ON = "M9.5,5.5L16,12l-6.5,6.5"
    const val TICK = "M4.5,12.5l5,5L19.5,7"
    const val ALARM = "M12,3L22,20.5H2ZM12,9.5v5M12,17.5v.1"
    const val ALERT = "M12,4v10M12,19.5v.1"
    const val INFO = "M12,3a9,9 0 1,0 0,18a9,9 0 1,0 0,-18ZM12,11v5.5M12,7.6v.1"
    const val HARDER = BARS + "M7,3v7M3.5,6.5h7"
    const val EASIER = BARS + "M3.5,6.5h7"
    const val NOTHING = "M12,3.5a8.5,8.5 0 1,0 0,17a8.5,8.5 0 1,0 0,-17ZM6,6L18,18"

    fun of(a: Action) = when (a) {
        Action.PAGE_BACK -> PAGE + "M13.7,8L9.7,12l4,4"
        Action.PAGE_NEXT -> PAGE + "M10.3,8l4,4 -4,4"
        Action.LAP -> "M6,21.5V4H19l-3,4.5 3,4.5H6"
        Action.PAUSE -> "M12,3a9,9 0 1,0 0,18a9,9 0 1,0 0,-18ZM9.7,8.8v6.4M14.3,8.8v6.4"
        Action.BELL -> "M12,4a5.5,5.5 0 0,0 -5.5,5.5V13L4.5,17H19.5L17.5,13V9.5A5.5,5.5 0 0,0 12,4ZM12,2.5V4M9.8,20a2.3,2.3 0 0,0 4.4,0"
        Action.DRAWER -> PAGE + "M5,15.5H19M9.5,11.5L12,9l2.5,2.5"
        Action.CONTROL_CENTER -> "M3,7.5H12M18,7.5H21M15,4.5a3,3 0 1,0 0,6a3,3 0 1,0 0,-6ZM3,16.5H6M12,16.5H21M9,13.5a3,3 0 1,0 0,6a3,3 0 1,0 0,-6Z"
        Action.ZOOM_IN -> LENS + "M10.5,7.5v6"
        Action.ZOOM_OUT -> LENS
        Action.SHOW_MAP -> "M3,6.5L9,4l6,2.5L21,4V17.5L15,20l-6,-2.5L3,20ZM9,4V17.5M15,6.5V20"
        Action.PIN -> "M12,21.5C8,17 5.5,13.5 5.5,10a6.5,6.5 0 0,1 13,0C18.5,13.5 16,17 12,21.5ZM12,7.7a2.3,2.3 0 1,0 0,4.6a2.3,2.3 0 1,0 0,-4.6Z"
        Action.RAIN_LOCK -> "M7,11H17a2,2 0 0,1 2,2v6.5a2,2 0 0,1 -2,2H7a2,2 0 0,1 -2,-2V13a2,2 0 0,1 2,-2ZM8,11V7a4,4 0 0,1 8,0v4M12,14.2c-.9,1.1 -1.3,1.7 -1.3,2.4a1.3,1.3 0 0,0 2.6,0c0,-.7 -.4,-1.3 -1.3,-2.4Z"
        Action.BATTERY_SAVE -> "M4.5,7.5H17a2,2 0 0,1 2,2v5a2,2 0 0,1 -2,2H4.5a2,2 0 0,1 -2,-2v-5a2,2 0 0,1 2,-2ZM22,11v2M6.5,11.2v1.6"
        Action.SCREEN_OFF -> PAGE + "M3,3L21,21"
        Action.KEY_SELECT -> KEYS + "M21.5,14.5v4M9.3,12.3l2,2 3.4,-4.3"
        Action.KEY_BACK -> KEYS + "M2.5,14.5v4M13.2,8.8L10,12l3.2,3.2"
        Action.GEAR_UP -> HARDER
        Action.GEAR_DOWN -> EASIER
        Action.NONE -> NOTHING
    }

    /** For a lever that moves [by] virtual gears. */
    fun gears(by: Int) = if (by > 0) HARDER else if (by < 0) EASIER else NOTHING

    private val paths = HashMap<String, Path>()
    private val paint by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND } }

    /** Paints one, [size] wide, around [x],[y]. */
    fun draw(c: Canvas, icon: String, x: Float, y: Float, size: Float, color: Int) {
        val path = paths.getOrPut(icon) { PathParser.createPathFromPathData(icon) }
        paint.color = color
        c.save()
        c.translate(x - size / 2, y - size / 2)
        c.scale(size / 24, size / 24)
        c.drawPath(path, paint)
        c.restore()
    }
}

/** One icon as a view, as big as the view. */
@SuppressLint("ViewConstructor")
class IconView(context: Context, private val look: Look, icon: String, tone: Tone) : View(context) {
    var icon = icon
        set(v) { if (v != field) { field = v; invalidate() } }
    var tone = tone
        set(v) { if (v != field) { field = v; invalidate() } }

    override fun onDraw(c: Canvas) = Icons.draw(c, icon, width / 2f, height / 2f, minOf(width, height).toFloat(), look[tone])
}

/** How each kind of press goes, as a short film that repeats, and as a sign. */
object Film {
    const val LENGTH = 2600L
    private const val HOLD_FROM = 300L
    private const val HOLD_FOR = 1100L

    /** Is the button down at this moment of the film? */
    fun down(p: Press, at: Long): Boolean = when (p) {
        Press.CLICK -> at in 400..600
        Press.DOUBLE -> at in 400..560 || at in 760..920
        Press.HOLD -> at in HOLD_FROM..HOLD_FROM + HOLD_FOR + 400
    }

    /** How much of a long press is done, 0 to 1. */
    fun held(p: Press, at: Long): Float = if (p == Press.HOLD && down(p, at)) ((at - HOLD_FROM) / HOLD_FOR.toFloat()).coerceAtMost(1f) else 0f

    /** One dot, two dots, or a bar: click, double, hold. Centred on [x],[y], for a text of [size]. */
    fun sign(c: Canvas, p: Press, x: Float, y: Float, size: Float, paint: Paint) {
        val r = size * .3f
        when (p) {
            Press.CLICK -> c.drawCircle(x, y, r, paint)
            Press.DOUBLE -> { c.drawCircle(x - r * 1.5f, y, r, paint); c.drawCircle(x + r * 1.5f, y, r, paint) }
            Press.HOLD -> c.drawRoundRect(x - r * 2.9f, y - r, x + r * 2.9f, y + r, r, r, paint)
        }
    }
}

/** A part of the bike that was pressed glows for a moment. */
class Glow {
    var at = 0L
    /** 1 at the press, fading to 0. */
    fun now(): Float = if (at == 0L) 0f else (1f - (SystemClock.elapsedRealtime() - at) / LASTS.toFloat()).coerceIn(0f, 1f)

    companion object { const val LASTS = 4000L }
}

/**
 * The handlebar as the rider sees it, with the two Smart Buttons; a pressed one lights up. The
 * Karoo in the picture shows whether the buttons are heard.
 */
@SuppressLint("ViewConstructor")
class HandlebarView(context: Context, private val look: Look) : View(context) {
    private val glow = mapOf(true to Glow(), false to Glow())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD; letterSpacing = .06f }
    private val still = Still { c -> (width / Shapes.BAR_WIDTH).let { c.scale(it, it) }; Drawing.BAR.draw(c, look) }

    var heard = true
        set(v) { if (v != field) { field = v; invalidate() } }

    fun pressed(left: Boolean, atUp: Long) {
        val g = glow.getValue(left)
        if (g.at == atUp) return
        g.at = atUp
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        still.draw(c, width, height)
        val k = width / Shapes.BAR_WIDTH
        c.scale(k, k)
        Icons.draw(c, if (heard) Icons.TICK else Icons.ALERT, Shapes.SCREEN_X, Shapes.SCREEN_Y, 38f, look[if (heard) Tone.OK else Tone.WARN])
        var again = false
        for ((left, g) in glow) {
            val x = if (left) Shapes.BAR_WIDTH - Shapes.BAR_BUTTON_X else Shapes.BAR_BUTTON_X
            val y = Shapes.BAR_BUTTON_Y
            val lit = g.now()
            words.color = look[if (lit > 0) Tone.OK else Tone.SOFT]
            c.drawText(if (left) "LEFT" else "RIGHT", if (left) 128f else Shapes.BAR_WIDTH - 128f, 264f, words)
            if (lit > 0) {
                paint.color = look.faint(Tone.OK, .16f + .3f * lit)
                c.drawCircle(x, y, 20f + 9f * lit, paint)
                again = true
            }
            paint.color = look[Tone.INK]
            c.drawCircle(x, y, if (lit > 0) 14f else 11f, paint)
            paint.color = look[if (lit > 0) Tone.OK else Tone.ACCENT]
            c.drawCircle(x, y, if (lit > 0) 11f else 8f, paint)
        }
        if (again) postInvalidateDelayed(50)
    }
}

/**
 * One lever from the inside, close up, with a line from its Smart Button to what a press does.
 * The button shows the kind of press, over and over; a real press turns it green.
 */
@SuppressLint("ViewConstructor")
class LeverView(context: Context, private val look: Look, private val slot: Slots.Slot, private val action: Action) : View(context) {
    private val glow = Glow()
    private val started = SystemClock.uptimeMillis()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = RectF()

    /** The lever, nose to the front of the bike: the right one's is on the left. */
    private val still = Still { c ->
        (width / 480f).let { c.scale(it, it) }
        if (slot.left) c.scale(-1f, 1f, 240f, 0f)
        c.translate(20f - 229f * SCALE, 20f - 107f * SCALE)
        c.scale(SCALE, SCALE)
        Drawing.LEVER.draw(c, look)
    }

    fun pressed(atUp: Long) { glow.at = atUp }

    override fun onDraw(c: Canvas) {
        still.draw(c, width, height)
        val k = width / 480f
        c.scale(k, k)
        val at = (SystemClock.uptimeMillis() - started) % Film.LENGTH
        val lit = glow.now() > 0
        val down = lit || Film.down(slot.press, at)

        val bx = (20f + (Shapes.BUTTON_X - 229f) * SCALE).let { if (slot.left) 480f - it else it }
        val by = 20f + (Shapes.BUTTON_Y - 107f) * SCALE
        val r = Shapes.BUTTON_R * SCALE + 4f
        val tone = if (lit) Tone.OK else Tone.ACCENT
        val out = if (slot.left) -1f else 1f

        // The line to the words beside the lever.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = look[tone]
        val corner = 480f * (if (slot.left) 1 else 0) + out * 176f
        c.drawLine(bx + out * r * .8f, by - r * .8f, corner, 40f, paint)
        c.drawLine(corner, 40f, corner + out * 14f, 40f, paint)
        words.textAlign = if (slot.left) Paint.Align.RIGHT else Paint.Align.LEFT
        val tx = corner + out * 24f
        words.typeface = Typeface.DEFAULT; words.textSize = 23f; words.color = look[Tone.SOFT]
        c.drawText(slot.press.words, tx, 32f, words)
        words.typeface = Typeface.DEFAULT_BOLD; words.textSize = 30f; words.color = look[if (lit) Tone.OK else Tone.INK]
        c.drawText(action.label, tx, 64f, words)

        // The button itself.
        paint.style = Paint.Style.FILL
        paint.color = look.faint(tone, if (down) .45f else .2f)
        c.drawCircle(bx, by, if (down) r + 19f else r + 12f, paint)
        paint.color = look[Tone.INK]
        c.drawCircle(bx, by, r + 3f, paint)
        paint.color = look[tone]
        c.drawCircle(bx, by, if (down) r - 2f else r, paint)
        val held = Film.held(slot.press, at)
        if (!lit && held > 0) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 6f
            ring.set(bx - r - 17f, by - r - 17f, bx + r + 17f, by + r + 17f)
            c.drawArc(ring, -90f, 360f * held, false, paint)
        }
        postInvalidateDelayed(40)
    }

    companion object {
        private const val SCALE = .84f
        const val HEIGHT = 262
    }
}

/** Both levers from the inside, for the virtual gears: paddles in one colour, thumb buttons in the other. */
@SuppressLint("ViewConstructor")
class LeversView(context: Context, private val look: Look, private val only: Levers.Slot? = null) : View(context) {
    private var last: Live.LeverSeen? = null
    private val glow = Glow()

    fun pressed(seen: Live.LeverSeen) {
        if (last == seen) return
        last = seen
        glow.at = seen.atUp
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val k = width / 480f
        c.scale(k, k)
        val lit = last?.slot?.takeIf { glow.now() > 0 }
        for (left in listOf(true, false)) {
            val colors = Levers.all.filter { it.left == left && (only == null || only == it) }
                .associate { it.part to if (it == lit) Tone.OK else if (it.thumb) Tone.SECOND else Tone.ACCENT }
            c.save()
            if (left) c.scale(-1f, 1f, 240f, 0f)
            c.translate(252f - 229f * SCALE, 6f - 107f * SCALE)
            c.scale(SCALE, SCALE)
            Drawing.LEVER.draw(c, look, colors)
            c.restore()
        }
        if (lit != null) postInvalidateDelayed(200)
    }

    companion object {
        private const val SCALE = .41f
        const val HEIGHT = 252
    }
}

/** A field of the table under the picture: what one press does. Tapped, it can be changed. */
@SuppressLint("ViewConstructor")
class ActionCell(context: Context, private val look: Look) : View(context) {
    private var icon = Icons.NOTHING
    private var label = ""
    private var tone = Tone.ACCENT
    private var quiet = false
    private var lit = false
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

    /** [quiet]: this press does nothing. [lit]: it was pressed just now. Says whether anything changed. */
    fun show(icon: String, label: String, tone: Tone, quiet: Boolean, lit: Boolean): Boolean {
        if (icon == this.icon && label == this.label && tone == this.tone && quiet == this.quiet && lit == this.lit) return false
        this.icon = icon; this.label = label; this.tone = tone; this.quiet = quiet; this.lit = lit
        invalidate()
        return true
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        words.color = look[if (lit) Tone.OK else if (quiet) Tone.SOFT else Tone.INK]
        // One line if it fits, else two.
        words.textSize = h * .24f
        val wide = words.measureText(label)
        val room = w * .92f
        val lines = if (wide <= room * 1.12f || ' ' !in label) listOf(label) else listOf(label.substringBefore(' '), label.substringAfter(' '))
        val widest = lines.maxOf { words.measureText(it) }
        if (widest > room) words.textSize *= room / widest
        val step = words.textSize * 1.12f
        val size = if (lines.size == 1) h * .42f else h * .34f
        val top = (h - size - step * lines.size - h * .05f) / 2
        Icons.draw(c, icon, w / 2, top + size / 2, size, look[if (lit) Tone.OK else if (quiet) Tone.SOFT else tone])
        lines.forEachIndexed { i, line -> c.drawText(line, w / 2, top + size + h * .05f + step * (i + .82f), words) }
    }
}

/** Between two fields: the kind of press as a sign, with its name. */
@SuppressLint("ViewConstructor")
class PressView(context: Context, private val look: Look, private val press: Press) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    override fun onDraw(c: Canvas) {
        val size = height * .2f
        paint.color = look[Tone.ACCENT]
        Film.sign(c, press, width / 2f, height * .4f, size * 1.1f, paint)
        paint.color = look[Tone.SOFT]
        paint.textSize = size
        c.drawText(press.label, width / 2f, height * .74f, paint)
    }
}

/** An on/off switch; the row it stands in takes the tap. */
@SuppressLint("ViewConstructor")
class SwitchView(context: Context, private val look: Look) : View(context) {
    var on = false
        set(v) { if (v != field) { field = v; invalidate() } }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()
        paint.color = look[if (on) Tone.OK else Tone.LINE]
        c.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, paint)
        paint.color = look[if (on || !look.night) Tone.CARD else Tone.SOFT]
        c.drawCircle(if (on) w - h / 2 else h / 2, h / 2, h * .38f, paint)
    }
}
