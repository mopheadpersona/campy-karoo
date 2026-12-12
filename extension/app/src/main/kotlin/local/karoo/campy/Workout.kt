package local.karoo.campy

import org.w3c.dom.Element
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt

/** One block of a workout: ERG at a share of FTP (a ramp when [from] and [to] differ), or free. */
sealed class Step {
    abstract val seconds: Int

    data class Erg(override val seconds: Int, val from: Double, val to: Double, val cadence: Int? = null) : Step() {
        fun shareAt(t: Double) = from + (to - from) * (t / seconds).coerceIn(0.0, 1.0)
    }

    /** ERG off: the rider shifts the virtual gears ("FreeRide" and "MaxEffort" in a .zwo file). */
    data class Free(override val seconds: Int, val maxEffort: Boolean = false) : Step()
}

class Workout(val name: String, val steps: List<Step>) {
    val seconds: Int = steps.sumOf { it.seconds }

    data class Spot(val index: Int, val step: Step, val inStep: Double) {
        val left: Double get() = step.seconds - inStep
    }

    /** Where [t] seconds into the workout falls, or null when it is over. */
    fun at(t: Double): Spot? {
        var start = 0.0
        steps.forEachIndexed { i, s ->
            if (t < start + s.seconds) return Spot(i, s, t - start)
            start += s.seconds
        }
        return null
    }

    /** Watts to hold at [t], or null for a free block (or after the end). */
    fun watts(t: Double, ftp: Int): Int? {
        val spot = at(t) ?: return null
        val step = spot.step as? Step.Erg ?: return null
        return (step.shareAt(spot.inStep) * ftp).roundToInt()
    }

    companion object {
        /**
         * Reads a Zwift workout file (.zwo). The ones found on the web work as they are; a
         * FreeRide block is our "hole" where ERG lets go and the gears take over.
         */
        fun parseZwo(input: InputStream, fallbackName: String): Workout {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(input)
            val root = doc.documentElement
            val name = root.getElementsByTagName("name").item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackName
            val body = root.getElementsByTagName("workout").item(0) as? Element
                ?: throw IllegalArgumentException("no <workout> in $fallbackName")
            val steps = ArrayList<Step>()
            val kids = body.childNodes
            for (i in 0 until kids.length) {
                val e = kids.item(i) as? Element ?: continue
                fun num(vararg names: String): Double? = names.firstNotNullOfOrNull { n -> e.getAttribute(n).takeIf { it.isNotBlank() }?.toDoubleOrNull() }
                val seconds = num("Duration")?.roundToInt() ?: 0
                val cadence = num("Cadence")?.roundToInt()
                when (e.tagName.lowercase()) {
                    "warmup", "cooldown", "ramp" -> {
                        val low = num("PowerLow", "Power") ?: 0.5
                        val high = num("PowerHigh", "Power") ?: low
                        if (seconds > 0) steps += Step.Erg(seconds, low, high, cadence)
                    }
                    "steadystate", "solidstate" -> {
                        val p = num("Power") ?: run {
                            val low = num("PowerLow"); val high = num("PowerHigh")
                            if (low != null && high != null) (low + high) / 2 else low ?: high
                        } ?: 0.6
                        if (seconds > 0) steps += Step.Erg(seconds, p, p, cadence)
                    }
                    "intervalst" -> {
                        val repeat = num("Repeat")?.roundToInt() ?: 1
                        val on = num("OnDuration")?.roundToInt() ?: 0
                        val off = num("OffDuration")?.roundToInt() ?: 0
                        val onP = num("OnPower", "PowerOnHigh", "PowerOnLow") ?: 1.0
                        val offP = num("OffPower", "PowerOffLow", "PowerOffHigh") ?: 0.5
                        repeat(repeat) {
                            if (on > 0) steps += Step.Erg(on, onP, onP, num("Cadence")?.roundToInt())
                            if (off > 0) steps += Step.Erg(off, offP, offP, num("CadenceResting")?.roundToInt())
                        }
                    }
                    "freeride" -> if (seconds > 0) steps += Step.Free(seconds)
                    "maxeffort" -> if (seconds > 0) steps += Step.Free(seconds, maxEffort = true)
                    // textevent and anything unknown: skipped
                }
            }
            return Workout(name, steps)
        }
    }
}

fun clock(seconds: Double): String {
    val s = seconds.roundToInt().coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
