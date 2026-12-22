package local.karoo.campy

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** What a colour is for, by day and by night. The drawings (Shapes.kt) name their colours the same way. */
enum class Tone(val day: String, val night: String) {
    PAGE("#ECEFF2", "#000000"),
    CARD("#FFFFFF", "#1D2329"),
    INK("#14181C", "#FFFFFF"),
    SOFT("#505C66", "#AEB9C2"),
    LINE("#C9D0D6", "#39424A"),
    /** The Smart Buttons, and what can be tapped. */
    ACCENT("#0F6BD9", "#4AA3FF"),
    /** The shift levers' second part, next to the first in [ACCENT]. */
    SECOND("#7A3FD0", "#BE9BFF"),
    /** Pressed just now, and what is in order. */
    OK("#0F8A45", "#37D67A"),
    WARN("#B34700", "#FFA53C"),
    // Only in the drawings
    FINE("#8B98A3", "#77838D"),
    BODY("#FFFFFF", "#22282E"),
    PART("#DFE5EA", "#363F47"),
    SHADE("#C3CCD4", "#11161A"),
    GLASS("#CFE3F7", "#17324D"),
    TRIM("#B7C8C5", "#4D615E"),
}

class Look(val night: Boolean) {
    private val colors = IntArray(Tone.entries.size) { i -> Tone.entries[i].let { Color.parseColor(if (night) it.night else it.day) } }

    operator fun get(t: Tone): Int = colors[t.ordinal]

    /** The same colour, see-through: [alpha] from 0 to 1. */
    fun faint(t: Tone, alpha: Float): Int = (this[t] and 0xFFFFFF) or ((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24)
}

/** The pieces the screen is put together from. Sizes are in 480ths of its width: pixels on a Karoo. */
class Kit(private val context: Context, val look: Look) {
    private val unit = context.resources.displayMetrics.widthPixels / 480f

    fun px(v: Int) = (v * unit).roundToInt()

    fun text(size: Int, tone: Tone = Tone.INK, bold: Boolean = false, says: String = "") = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size * unit)
        setTextColor(look[tone])
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        text = says
    }

    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun row() = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    fun icon(icon: String, tone: Tone) = IconView(context, look, icon, tone)

    /** A rounded background, with an edge if [edge] is given; [touch] makes it answer a tap. */
    fun plate(tone: Tone = Tone.CARD, edge: Tone? = null, radius: Int = 14, touch: Boolean = false): Drawable {
        fun shape(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = px(radius).toFloat() }
        val base = shape(look[tone]).apply { if (edge != null) setStroke(px(3), look[edge]) }
        return if (touch) RippleDrawable(ColorStateList.valueOf(look.faint(Tone.ACCENT, .3f)), base, shape(Color.WHITE)) else base
    }
}

/** Adds a view with its size: [w] and [h] in the kit's units, or [FILL] and [WRAP]; [share] of what is left over. */
fun LinearLayout.add(kit: Kit, v: View, w: Int = FILL, h: Int = WRAP, share: Float = 0f, above: Int = 0, beside: Int = 0) {
    fun size(n: Int) = if (n < 0) n else kit.px(n)
    addView(v, LinearLayout.LayoutParams(size(w), size(h), share).apply { topMargin = kit.px(above); leftMargin = kit.px(beside); rightMargin = kit.px(beside) })
}

const val FILL = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
