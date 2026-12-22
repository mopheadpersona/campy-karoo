package local.karoo.campy

import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.round
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan

/**
 * Virtual gears, as multiples of the real gear (the chainring on the Zwift Cog): from 0.6 times
 * it to a little over 2 times, each [stepPercent] harder than the one below. The chain
 * stays on the Cog; only the trainer's resistance changes. (How easy the easiest gear can feel
 * is also bounded by the trainer's own least resistance at that flywheel speed.)
 *
 * How it came to these: Zwift's own 24 gears, 9 % apart, take too many clicks. With 20 % a gear is
 * worth a press, and so it was up to 0.8, from 0.4 times the real gear on. But in the middle, where
 * one rides most, such a step is 1.6 times the watts, too much for steady riding. And a KICKR CORE
 * gives no less than about 80 W at 90 rpm, so on it everything below 0.6 felt the same, while
 * beyond about 2 times hardly anything was used.
 *
 * So now it goes from 0.6 to about 2.06 times the real gear by 12 %: again 12 gears, each about 1.35
 * times the watts of the one below at the same cadence, and the thumb button takes two at once. It
 * starts in the lightest, about Zwift's 8th or 9th, light enough to roll off. Whoever wants it
 * finer or coarser takes 10, 15 or 20 % on the Gears page: the range stays the same, so there are
 * more gears then, or fewer.
 */
class Gears(val stepPercent: Int = DEFAULT_STEP, start: Int? = null) {
    private val step = 1 + stepPercent / 100.0
    val count: Int = 1 + ceil(ln(HIGHEST / LOWEST) / ln(step) - 1e-9).toInt()

    /** 1 is the easiest, [count] the hardest. */
    var number: Int = (start ?: nearest(START)).coerceIn(1, count)
        private set

    /** How many times the real gear this one is. */
    val factor: Double get() = factorOf(number)

    fun factorOf(n: Int): Double = LOWEST * step.pow(n - 1)

    /** The gear closest to [factor] times the real one. */
    fun nearest(factor: Double): Int = (1 + round(ln(factor / LOWEST) / ln(step)).toInt()).coerceIn(1, count)

    /** Moves by [by] gears (plus is harder); false when already at the end. */
    fun shift(by: Int): Boolean {
        val next = (number + by).coerceIn(1, count)
        if (next == number) return false
        number = next
        return true
    }

    fun set(n: Int) { number = n.coerceIn(1, count) }

    companion object {
        const val LOWEST = 0.6
        const val HIGHEST = 2.06
        /** Light enough to roll off; it is the lightest gear. */
        const val START = 0.6
        const val DEFAULT_STEP = 12
        val STEPS = listOf(10, 12, 15, 20)
    }
}

/**
 * What to tell the trainer so pedalling feels like the virtual gear on the road.
 *
 * The rider pedals the real gear (chainring on the Zwift Cog); the trainer reports the speed of
 * that gear, vTrainer. In a virtual gear k times as big, the same cadence would ride k times as
 * fast, so the rider should push k times the road's force at that speed:
 *
 *     road force at v:      F(v) = m g (sin a + crr cos a) + 0.5 rho CdA v^2
 *     trainer must give:    k F(k vTrainer) = k m g (sin a + crr cos a) + 0.5 (rho CdA k^3) vTrainer^2
 *
 * The trainer's simulation does F = mT g (sin a' + crr' cos a') + 0.5 cw vTrainer^2 itself, at
 * once, from its own speed. So the air part goes into cw (rho CdA k^3; what does not fit in one
 * byte is added to the grade at the present speed), and the rest into the grade, scaled by the
 * rider's weight over the weight the trainer assumes (mT, found on the first test).
 */
object Physics {
    const val G = 9.81
    const val RHO = 1.2

    data class Rider(val massKg: Double, val cda: Double = 0.32, val crr: Double = 0.004)

    data class Sim(val gradePercent: Double, val cw: Double, val crr: Double) {
        override fun toString() = "grade %.2f %%, cw %.2f, crr %.4f".format(gradePercent, cw, crr)
    }

    /** The road's force at [v] m/s on a [grade] (0.05 = 5 %). */
    fun roadForce(r: Rider, v: Double, grade: Double): Double {
        val a = atan(grade)
        return r.massKg * G * (sin(a) + r.crr * cos(a)) + 0.5 * RHO * r.cda * v * v
    }

    /** Power the rider needs for [v] m/s on a [grade]. */
    fun roadPower(r: Rider, v: Double, grade: Double) = roadForce(r, v, grade) * v

    /**
     * The simulation values for the trainer. [k] = virtual ratio / real ratio,
     * [trainerMassKg] = the weight the trainer's own simulation uses.
     */
    fun simFor(r: Rider, k: Double, vTrainer: Double, roadGrade: Double, trainerMassKg: Double): Sim {
        val wantedCw = RHO * r.cda * k * k * k
        val cw = min(wantedCw, Ftms.MAX_CW)
        val airLeft = 0.5 * (wantedCw - cw) * vTrainer * vTrainer          // air force cw can't carry
        val a = atan(roadGrade)
        val climb = k * r.massKg * G * (sin(a) + r.crr * cos(a)) + airLeft  // the rest, in newtons
        // The trainer gives mT g sin(a') for a grade a'; find a' (crr' is 0, folded in above).
        val s = (climb / (trainerMassKg * G)).coerceIn(-0.95, 0.95)
        val grade = tan(asin(s)) * 100
        return Sim(grade.coerceIn(-40.0, 40.0), cw, 0.0)
    }

    /** Power the trainer gives at [vTrainer] for a [Sim], by the same formula: for checking. */
    fun trainerPower(sim: Sim, vTrainer: Double, trainerMassKg: Double): Double {
        val a = atan(sim.gradePercent / 100)
        val f = trainerMassKg * G * (sin(a) + sim.crr * cos(a)) + 0.5 * sim.cw * vTrainer * vTrainer
        return max(0.0, f * vTrainer)
    }
}
