package local.karoo.campy

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.StreamState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The groupset's parts with a battery of their own, by the number the groupset gives them (ANT+ common page 82). */
enum class Part(val id: Int, val label: String, private val coin: Boolean) {
    FRONT(1, "Front derailleur", false), REAR(2, "Rear derailleur", false), LEFT(3, "Left lever", true), RIGHT(4, "Right lever", true);

    /** What a low battery asks for: the levers run on a coin cell, the derailleurs are charged. */
    val cure get() = if (coin) "new battery soon" else "charge it soon"

    companion object { fun of(id: Int): Part? = entries.firstOrNull { it.id == id } }
}

/** How full a part's battery was, and when the groupset said so ([atMs]: the clock's time). */
data class Charge(val level: Battery, val atMs: Long)

/**
 * The batteries of one groupset, the last that was heard of each. What isn't in here isn't on the
 * bike as far as we know: gravel groupsets have no front derailleur, and some riders shift with
 * one lever and only brake with the other.
 */
data class Charges(val sensor: String = "", val of: Map<Part, Charge> = emptyMap()) {
    /** Another groupset (a second bike) starts anew. */
    fun with(sensor: String, part: Part, charge: Charge) = Charges(sensor, (if (sensor == this.sensor) of else emptyMap()) + (part to charge))

    fun save() = (listOf(sensor) + of.map { (p, c) -> "${p.id} ${c.level.ordinal} ${c.atMs}" }).joinToString(";")

    companion object {
        fun load(s: String): Charges = Charges(s.substringBefore(';'), s.split(';').drop(1).mapNotNull { one ->
            val (id, level, at) = one.split(' ').mapNotNull { it.toLongOrNull() }.takeIf { it.size == 3 } ?: return@mapNotNull null
            (Part.of(id.toInt()) ?: return@mapNotNull null) to Charge(Battery.entries.getOrNull(level.toInt()) ?: return@mapNotNull null, at)
        }.toMap())
    }
}

/**
 * The gear the chain is in, counted from the easiest as the Karoo does: cog 1 is the biggest one,
 * ring 1 the smallest. The teeth are only known if the rider told the Karoo (Configure Gearing).
 * [ring] is null when the groupset doesn't say: without a front derailleur it speaks of two
 * chainrings all the same, but not of which one (Super Record X, 22.12.2026).
 */
data class RealGear(val cog: Int, val cogs: Int, val ring: Int?, val rings: Int?, val cogTeeth: Int? = null, val ringTeeth: Int? = null) {
    companion object {
        fun of(rear: StreamState, front: StreamState): RealGear? {
            val r = (rear as? StreamState.Streaming)?.dataPoint?.values ?: return null
            val f = (front as? StreamState.Streaming)?.dataPoint?.values.orEmpty()
            fun Map<String, Double>.whole(field: String) = get(field)?.toInt()?.takeIf { it > 0 }
            val cog = r.whole(DataType.Field.SHIFTING_REAR_GEAR) ?: return null
            val rings = f.whole(DataType.Field.SHIFTING_FRONT_GEAR_MAX)
            return RealGear(
                cog, maxOf(cog, r.whole(DataType.Field.SHIFTING_REAR_GEAR_MAX) ?: 0),
                f.whole(DataType.Field.SHIFTING_FRONT_GEAR)?.takeIf { it <= (rings ?: 3) }, rings,
                r.whole(DataType.Field.SHIFTING_REAR_GEAR_TEETH), f.whole(DataType.Field.SHIFTING_FRONT_GEAR_TEETH),
            )
        }
    }
}

/** Campagnolo's 13-speed cassettes and chainrings, so that a gear can be told in teeth (campagnolo.com, 23.12.2026). */
object Gearing {
    val CASSETTES: Map<String, List<Int>> = listOf(
        listOf(10, 11, 12, 13, 14, 15, 16, 17, 18, 20, 23, 26, 29),
        listOf(10, 11, 12, 13, 14, 15, 16, 18, 20, 23, 26, 29, 33),
        listOf(11, 12, 13, 14, 15, 16, 17, 18, 20, 23, 26, 29, 32),
        listOf(11, 12, 13, 14, 15, 16, 18, 20, 23, 26, 29, 32, 36),
        listOf(9, 10, 11, 12, 13, 14, 16, 18, 21, 25, 30, 36, 42),
        listOf(10, 11, 12, 13, 14, 16, 18, 21, 25, 30, 36, 42, 48),
    ).associateBy { "${it.first()}-${it.last()}" }

    /** Those of the X groupsets, which have a rear derailleur of their own. */
    val GRAVEL = setOf("9-42", "10-48")

    /** Chosen, but not in our lists: then we don't ask again. */
    const val OTHER = "-"

    val DOUBLES = listOf("55/39", "54/39", "53/39", "52/36", "50/34", "48/32", "45/29")
    val SINGLES = listOf("52", "50", "48", "46", "44", "42", "40", "38")

    /** Teeth of a cog of the chosen cassette, or null if none is chosen or it has another number of cogs. */
    fun cog(cassette: String, cog: Int, cogs: Int): Int? = CASSETTES[cassette]?.takeIf { it.size == cogs }?.getOrNull(cogs - cog)

    /** Teeth of the chainring: with only one it is that, with two the groupset has to say which. */
    fun ring(rings: String, ring: Int?): Int? {
        val teeth = rings.split('/').mapNotNull { it.toIntOrNull() }.sorted()
        return if (teeth.size == 1) teeth[0] else ring?.let { teeth.getOrNull(it - 1) }
    }
}

/** What the picture of the bike and the gear field show. */
data class BikeFace(
    /** "48×17"; "17T" while the chainring isn't known, "4/13" while the cassette isn't, "–" without a gear. */
    val number: String,
    val cog: Int?,
    /** How high each cog stands in the row, 0 to 1, from the biggest one on the left. */
    val cogs: List<Float>,
    /** The parts that were heard of, with their batteries. */
    val levels: Map<Part, Battery>,
    /** The rear derailleur of the X groupsets, not the one for the road. */
    val gravel: Boolean,
    /** A few words for the gear field: why there is no gear, or which battery is low. */
    val note: String = "",
    /** The rider hasn't said yet which cassette it is, and the Karoo doesn't know it either. */
    val ask: Boolean = false,
) {
    val front get() = Part.FRONT in levels
    val low: Part? get() = Part.entries.firstOrNull { levels[it]?.low == true }

    companion object {
        private const val COGS = 13

        fun of(gear: RealGear?, charges: Charges, cassette: String, rings: String, groupset: Groupset): BikeFace {
            val cogs = gear?.cogs ?: COGS
            val cog = gear?.let { it.cogTeeth ?: Gearing.cog(cassette, it.cog, it.cogs) }
            val ring = gear?.let { it.ringTeeth ?: Gearing.ring(rings, it.ring) }
            val levels = charges.of.mapValues { it.value.level }
            val face = BikeFace(
                when { gear == null -> "–"; cog == null -> "${gear.cog}/${gear.cogs}"; ring == null -> "${cog}T"; else -> "$ring×$cog" },
                gear?.cog, heights(Gearing.CASSETTES[cassette]?.takeIf { it.size == cogs }, cogs), levels,
                gravel = if (cassette in Gearing.CASSETTES) cassette in Gearing.GRAVEL else Part.FRONT !in levels,
                ask = gear != null && cog == null && cassette.isEmpty(),
            )
            val low = face.low
            return face.copy(note = when {
                gear == null -> when (groupset) { Groupset.MISSING -> "not paired"; Groupset.AWAY -> "asleep"; else -> "looking" }
                low == Part.REAR -> "battery low"
                low != null -> "${low.label.lowercase(Locale.US)} low"
                else -> ""
            })
        }

        /** By the teeth if the cassette is known, else the usual shape: small steps for the small cogs. */
        fun heights(teeth: List<Int>?, cogs: Int): List<Float> = (0 until cogs).map { i ->
            val part = if (teeth != null) (teeth[cogs - 1 - i] - teeth.first()) / (teeth.last() - teeth.first()).toFloat()
            else Math.pow((cogs - 1 - i) / maxOf(1, cogs - 1).toDouble(), 1.4).toFloat()
            .3f + .7f * part
        }

        fun now() = of(Live.realGear, Live.charges, Live.cassette, Live.rings, Live.groupset)

        /** For the Karoo's field picker and page editor. */
        val SAMPLE = of(RealGear(6, COGS, null, 1), Charges("", mapOf(Part.REAR to Charge(Battery.NEW, 0))), "10-48", "42", Groupset.HERE)

        /** The line under the picture, and whether it is a warning. */
        fun hint(face: BikeFace, charges: Charges, groupset: Groupset, nowMs: Long): Pair<String, Boolean> {
            val low = face.low
            val newest = charges.of.values.maxOfOrNull { it.atMs }
            return when {
                low != null -> "${low.label}: ${low.cure}" to true
                groupset == Groupset.MISSING -> "No groupset paired: see Set-up" to true
                groupset == Groupset.AWAY -> "Asleep. Open the Ride screen, move the bike." to false
                groupset != Groupset.HERE -> "Looking for the groupset. Move the bike." to false
                face.ask -> "Tap the gear to choose your cassette." to false
                newest == null -> "The batteries show within a minute." to false
                nowMs - newest > OLD_MS -> "Batteries as of ${SimpleDateFormat("d MMM", Locale.US).format(Date(newest))}." to false
                else -> "All batteries are fine." to false
            }
        }

        private const val OLD_MS = 24 * 3_600_000L
    }
}

/** Paints the bike's parts with their batteries, and the gear, on the add-on's page and in the ride field. */
object BikeArt {
    /** The page's picture is 480 wide and this high. */
    const val HEIGHT = 650

    /** Where the gear stands on the page, for the tap that changes the cassette: left, top, right, bottom. */
    fun gearAt(f: BikeFace) = if (f.front) listOf(8, 528, 212, 650) else listOf(6, 300, 238, 476)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG)

    fun page(c: Canvas, look: Look, f: BikeFace) {
        for (left in listOf(true, false)) {
            c.save()
            if (left) c.scale(-1f, 1f, 240f, 0f)
            part(c, look, Drawing.LEVER, .385f, 256f, 11f, 229f, 107f)
            c.restore()
        }
        gauge(c, look, 74f, 131f, f.levels[Part.LEFT])
        gauge(c, look, 406f, 131f, f.levels[Part.RIGHT])
        if (f.front) {
            part(c, look, Drawing.FRONT, .255f, 20f, 273f, 147f, 155f, f.levels[Part.FRONT])
            gauge(c, look, 112f, 475f, f.levels[Part.FRONT])
            rear(c, look, f, .375f, 219f, 247f)
            gauge(c, look, 388f, 581f, f.levels[Part.REAR])
            say(c, f.number, 20f, 587f, 56f, look[Tone.INK], 176f)
            row(c, look, f, 22f, 603f, 196f, 645f)
        } else {
            // One chainring: the rear derailleur gets its room.
            rear(c, look, f, .415f, 186f, 262f)
            gauge(c, look, 412f, 556f, f.levels[Part.REAR])
            say(c, f.number, 18f, 372f, 72f, look[Tone.INK], 212f)
            row(c, look, f, 20f, 396f, 230f, 464f)
        }
    }

    private fun rear(c: Canvas, look: Look, f: BikeFace, k: Float, x: Float, y: Float) =
        if (f.gravel) part(c, look, Drawing.REAR_X, k, x, y, 181f, 140f, f.levels[Part.REAR])
        else part(c, look, Drawing.REAR, k, x, y, 198f, 102f, f.levels[Part.REAR])

    /** The field on a ride page: with the derailleur if there is room, else the gear alone. */
    fun field(c: Canvas, w: Int, h: Int, f: BikeFace, night: Boolean) {
        val look = Look(night)
        c.drawColor(if (night) Color.BLACK else Color.WHITE)
        val ink = look[Tone.INK]
        val note = look[if (f.low != null && f.cog != null) Tone.WARN else Tone.SOFT]
        if (h >= 170 && w >= h * 1.15f) {
            val s = minOf(w / 480f, h / 300f)
            val top = (h - 300 * s) / 2
            rear(c, look, f, .335f * s, 14 * s, top + 12 * s)
            val l = 262 * s
            val r = w - 16 * s
            say(c, f.number, (l + r) / 2, top + 132 * s, 74 * s, ink, r - l, Paint.Align.CENTER)
            row(c, look, f, l, top + 164 * s, r, top + 236 * s)
            say(c, f.note, r, top + 276 * s, 24 * s, note, r - l, Paint.Align.RIGHT)
        } else if (GearArt.beside(w, h)) {
            val pad = h * .12f
            say(c, f.number, w * .22f, h / 2f + h * .2f, h * .56f, ink, w * .39f, Paint.Align.CENTER)
            if (f.cog == null) say(c, f.note, w * .7f, h / 2f + h * .1f, h * .26f, note, w * .5f, Paint.Align.CENTER)
            else row(c, look, f, w * .45f, pad * 1.4f, w - pad, h - pad * 1.4f)
        } else {
            val pad = w * .067f
            say(c, f.number, w / 2f, h * .45f, h * .38f, ink, w - 2 * pad, Paint.Align.CENTER)
            if (f.cog == null) say(c, f.note, w / 2f, h * .78f, h * .18f, note, w - 2 * pad, Paint.Align.CENTER)
            else row(c, look, f, pad, h * .57f, w - pad, h * .905f)
        }
    }

    /** A drawing [k] times its size, its corner [fromX],[fromY] at [x],[y]; its battery in the colour of its level. */
    private fun part(c: Canvas, look: Look, d: Drawing, k: Float, x: Float, y: Float, fromX: Float, fromY: Float, level: Battery? = null) {
        c.save()
        c.translate(x - fromX * k, y - fromY * k)
        c.scale(k, k)
        d.draw(c, look, if (level == null) emptyMap() else mapOf("BATTERY" to tone(level)))
        c.restore()
    }

    private fun tone(level: Battery) = if (level.low) Tone.WARN else Tone.OK

    /** Five bars around [x], and the level in a word under them. Nothing for a part that was never heard of. */
    private fun gauge(c: Canvas, look: Look, x: Float, y: Float, level: Battery?) {
        if (level == null) return
        for (i in 0 until 5) {
            fill.color = look[if (i < level.bars) tone(level) else Tone.LINE]
            val l = x - 45.5f + i * 19f
            c.drawRoundRect(l, y, l + 15f, y + 11f, 3f, 3f, fill)
        }
        say(c, level.short, x, y + 32f, 20f, look[if (level.low) Tone.WARN else Tone.SOFT], 110f, Paint.Align.CENTER, bold = level.low)
    }

    /** The cassette as the rider looks down on it: the big cogs by the wheel, on the left. The one in use is lit. */
    private fun row(c: Canvas, look: Look, f: BikeFace, l: Float, t: Float, r: Float, b: Float) {
        val n = f.cogs.size
        val gap = ((r - l) / n * .24f).coerceAtLeast(2f)
        val w = (r - l - gap * (n - 1)) / n
        val round = minOf(3f, w / 3)
        f.cogs.forEachIndexed { i, part ->
            val x = l + i * (w + gap)
            fill.color = if (i + 1 == f.cog) look[Tone.ACCENT] else if (look.night) Color.rgb(75, 75, 75) else Color.rgb(190, 190, 190)
            c.drawRoundRect(x, b - (b - t) * part, x + w, b, round, round, fill)
        }
    }

    /** One line of text on the baseline [y], made smaller if it is wider than [room]. */
    private fun say(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, room: Float, align: Paint.Align = Paint.Align.LEFT, bold: Boolean = true) {
        if (s.isEmpty()) return
        words.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        words.color = color
        words.textAlign = align
        words.textSize = size
        val wide = words.measureText(s)
        if (wide > room) words.textSize = size * room / wide
        c.drawText(s, x, y, words)
    }
}

/** The picture on the page "Bike". Painted only when something has changed. */
@SuppressLint("ViewConstructor")
class BikeView(context: Context, private val look: Look) : View(context) {
    private var face: BikeFace? = null

    fun show(f: BikeFace) {
        if (f == face) return
        face = f
        contentDescription = "Gear ${f.number}. " + f.levels.entries.sortedBy { it.key }.joinToString(", ") { (part, level) -> "${part.label}: ${level.short}" }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val k = width / 480f
        c.scale(k, k)
        face?.let { BikeArt.page(c, look, it) }
    }
}
