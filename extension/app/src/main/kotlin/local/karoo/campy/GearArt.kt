package local.karoo.campy

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View

/** What the gear picture shows. */
data class GearFace(val gear: Int, val count: Int, val label: String) {
    /** At an end of the range: a press that way does nothing. */
    val end: String get() = when { count <= 0 -> ""; gear >= count -> "MAX"; gear <= 1 -> "MIN"; else -> "" }

    companion object {
        /** For the Karoo's field picker and page editor. */
        val SAMPLE = GearFace(5, 12, "FREE")

        fun now() = if (!Live.active) GearFace(0, 0, "OFF") else GearFace(Live.gear, Live.gearCount, Live.problem.ifEmpty { Live.mode })

        /**
         * What keeps the gears from working, so a press that does nothing explains itself:
         * "NO TRAINER", "NO LEVERS", "PEDAL FIRST" while the levers rest ([LeverHold]), or
         * empty when all is well.
         */
        fun problem(trainerReady: Boolean, leversExpected: Boolean, leversReady: Boolean, resting: Boolean = false) = when {
            !trainerReady -> "NO TRAINER"
            leversExpected && !leversReady -> if (resting) "PEDAL FIRST" else "NO LEVERS"
            else -> ""
        }
    }
}

/**
 * The gear at a glance: the number as big as fits, a bar per gear (taller is harder), and what
 * the trainer is doing. One drawing for the data field and for the add-on's own screen.
 */
object GearArt {
    fun night(c: Context) =
        c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_NO

    /** In a wide, low cell the bars go beside the number instead of under it. */
    fun beside(w: Int, h: Int) = w > h * 2.6f

    fun draw(c: Canvas, w: Int, h: Int, f: GearFace, night: Boolean) {
        val ink = if (night) Color.WHITE else Color.BLACK
        val pale = if (night) Color.rgb(75, 75, 75) else Color.rgb(190, 190, 190)
        c.drawColor(if (night) Color.BLACK else Color.WHITE)
        val pad = minOf(w, h) * 0.07f
        val number = if (f.gear > 0) "${f.gear}" else "–"
        if (beside(w, h)) {
            val split = w * 0.36f
            fitted(c, number, pad, pad, split - pad, h - pad, ink)
            val textH = h * 0.26f
            line(c, f.label, f.end, split, pad, w - pad, textH, ink)
            bars(c, split, pad + textH + pad, w - pad, h - pad, f, ink, pale)
        } else {
            val textH = h * 0.16f
            val barsTop = h * 0.74f
            line(c, f.label, f.end, pad, pad, w - pad, textH, ink)
            fitted(c, number, pad, pad + textH + pad * 0.6f, w - pad, barsTop - pad, ink)
            bars(c, pad, barsTop, w - pad, h - pad, f, ink, pale)
        }
    }

    private fun paint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; typeface = Typeface.DEFAULT_BOLD }

    /** Digits have no tails, so their height is the text's bounds, not the font's line height. */
    private fun fitted(c: Canvas, s: String, l: Float, t: Float, r: Float, b: Float, color: Int) {
        val p = paint(color).apply { textSize = 100f; textAlign = Paint.Align.CENTER }
        // Sized for two digits whatever is shown, so the number doesn't jump between 9 and 10.
        val box = android.graphics.Rect()
        p.getTextBounds("88", 0, 2, box)
        p.textSize = 100f * minOf((r - l) / box.width(), (b - t) / box.height())
        p.getTextBounds("8", 0, 1, box)
        c.drawText(s, (l + r) / 2, (t + b) / 2 + box.height() / 2f, p)
    }

    /** A small line of text: [left] on the left, [right] on the right, shrunk if they'd meet. */
    private fun line(c: Canvas, left: String, right: String, l: Float, t: Float, r: Float, height: Float, color: Int) {
        val p = paint(color).apply { textSize = height }
        val wide = p.measureText(left) + if (right.isEmpty()) 0f else p.measureText("  $right")
        if (wide > r - l) p.textSize = height * (r - l) / wide
        val base = t + height * 0.85f
        c.drawText(left, l, base, p)
        if (right.isNotEmpty()) { p.textAlign = Paint.Align.RIGHT; c.drawText(right, r, base, p) }
    }

    private fun bars(c: Canvas, l: Float, t: Float, r: Float, b: Float, f: GearFace, on: Int, off: Int) {
        if (f.count <= 0) return
        val gap = ((r - l) / f.count * 0.2f).coerceAtLeast(2f)
        val w = (r - l - gap * (f.count - 1)) / f.count
        val p = Paint()
        for (i in 0 until f.count) {
            val h = (b - t) * (0.35f + 0.65f * (i + 1) / f.count)
            val x = l + i * (w + gap)
            p.color = if (i < f.gear) on else off
            c.drawRect(x, b - h, x + w, b, p)
        }
    }
}

/** The same picture on the add-on's own screen. */
class GearPanel(context: Context) : View(context) {
    private var face: GearFace? = null

    fun show(f: GearFace) {
        if (f == face) return
        face = f
        invalidate()
    }

    override fun onDraw(c: Canvas) { face?.let { GearArt.draw(c, width, height, it, night = true) } }
}
