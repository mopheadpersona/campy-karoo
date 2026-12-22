package local.karoo.campy

/**
 * How long to hold the groupset in its indoor mode.
 *
 * Held, the derailleur can't sleep: it sends eight messages a second for as long as the link is up.
 * Up to 0.9 an Indoor profile left on next to a trainer with power held it for ever. Now it is held
 * only while somebody rides: from the moment the trainer comes, until nobody has pedalled or
 * pressed a lever for [IDLE_MS] ([RIDE_IDLE_MS] while a ride is on, so a break never ends it).
 * After that they are taken back when the bike is moved ([stirred]) or at the first pedal stroke.
 *
 * The wait is long on purpose: once let go a lever moves the real derailleur, and on a trainer
 * with a single cog that lifts the chain off it.
 */
class LeverHold {
    private var usedAt: Long? = null

    /** An Indoor profile was chosen: whatever was before doesn't count. */
    fun begin() { usedAt = null }

    /** Somebody rides: the trainer's wheel turns, a lever was pressed. */
    fun used(now: Long) { usedAt = now }

    /**
     * The trainer is there: somebody is about to ride. Only the first time in a profile, for a
     * trainer whose link drops and comes back by itself would hold the levers again each time.
     */
    fun trainerCame(now: Long) { if (usedAt == null) usedAt = now }

    /** The trainer is there again after [goneMs]. That long it had no power: somebody came and plugged it in. */
    fun trainerBack(goneMs: Long) { if (goneMs >= IDLE_MS) usedAt = null }

    /**
     * The bike was moved while the levers rested: somebody is back. The first pedal stroke may
     * come too late, for the derailleur shows for three minutes only. Held for [STIRRED_MS], and
     * longer if they ride.
     */
    fun stirred(now: Long) { usedAt = now - IDLE_MS + STIRRED_MS }

    fun wanted(now: Long, rideOn: Boolean): Boolean =
        usedAt?.let { now - it < if (rideOn) RIDE_IDLE_MS else IDLE_MS } ?: false

    companion object {
        const val IDLE_MS = 10 * 60_000L
        const val RIDE_IDLE_MS = 30 * 60_000L
        const val STIRRED_MS = 5 * 60_000L

        /**
         * Let go, the derailleur waits for us to come back and ignores the shift levers: with presses
         * all the time the first real shift came exactly 60 s later (22.12.2026).
         * A connection without the greeting in between changes nothing.
         */
        const val WAITS_MS = 60_000L

        /** Seconds until it shifts for real again; 0 when it does. [freedAt]: when it was let go. */
        fun waitsFor(freedAt: Long?, now: Long): Int =
            if (freedAt == null) 0 else ((freedAt + WAITS_MS - now + 999) / 1000).coerceIn(0, WAITS_MS / 1000).toInt()

        /**
         * Let go, the derailleur shows on Bluetooth for three minutes more (four times to within a few
         * seconds, 183 s at the longest; 22.12.2026). Seen later than this, or
         * without having been held, it was woken: it stirs when the bike is moved.
         */
        const val SHOWS_MS = 3 * 60_000L + 30_000L

        fun quiet(leftAt: Long?, now: Long): Boolean = leftAt == null || now - leftAt > SHOWS_MS

        /** Does the trainer say that somebody is riding? A few watts can be noise at a standstill. */
        fun riding(d: Ftms.BikeData): Boolean =
            (d.speedKmh ?: 0.0) > 1 || (d.cadenceRpm ?: 0.0) > 0 || (d.powerW ?: 0) >= 10
    }
}

/**
 * An on/off setting of the Karoo that an add-on may write but not read: Android 12 hides Battery
 * Save (and Rain Lock) from apps. This is what can be known all the same:
 *  - a write tells whether it changed anything. If not, it was already so, and the opposite is
 *    written at once, so a press always does something;
 *  - Android tells when somebody else wrote it, only not what. That is the tile in the Control
 *    Center, so [on] turns around;
 *  - unless the Ride screen is just coming up: the first time after a start the Karoo writes both
 *    settings itself, a tenth of a second after its first page shows, and they are off then (seen
 *    on the Karoo 3, 22.12.2026). Taken for a change, that cost the first press of the day.
 *
 * Android holds its word back for ten seconds from an add-on in the background, and that is what we
 * are when the Ride screen comes up the first time after a real start (seen at two restarts,
 * 22.12.2026). So until its writing was seen once, a word that comes ten seconds
 * after a page is taken for it too, and later only if we were in the background at that page.
 *
 * Android's word about our own writes comes too, at once or, on a dark screen, ten seconds later.
 * It is counted off and changes nothing.
 *
 * [write] puts the value and tells whether that changed anything, [clock] is any running clock.
 */
class BlindSwitch(private val write: (Boolean) -> Boolean, private val clock: () -> Long) {
    /** What it should be now, as far as can be told. */
    var on = false
        private set
    private var owed = 0                    // words still to come about our own writes
    private var wroteAt = 0L
    private var pageAt: Long? = null
    private val openings = ArrayList<Long>()    // pages the Karoo may have written at, to be told late
    private var expected = true             // it writes once after a start, and that wasn't seen yet

    /** A press turns it around. Returns what it is now. */
    fun toggle(): Boolean {
        on = !on
        if (!put(on)) {                     // it was already so
            on = !on
            put(on)
        }
        return on
    }

    /** Android says that somebody wrote it. */
    fun changed() {
        val now = clock()
        if (owed > 0 && now - wroteAt <= LATE_MS) { owed--; return }
        owed = 0
        val opened = pageAt?.takeIf { now - it <= OPENING_MS }
            ?: openings.firstOrNull { now - it - HELD_BACK_MS in -AROUND_MS..AROUND_MS }
        if (opened == null) { on = !on; return }
        expected = false                    // the Karoo itself; told late, a press since then counts more
        if (wroteAt < opened) on = false
    }

    /**
     * The Ride screen shows a page: it was opened, or the page was turned. [heldBack]: we are in
     * the background, so Android may tell us ten seconds late what is written now.
     */
    fun pageShown(heldBack: Boolean) {
        val now = clock()
        pageAt = now
        openings.removeAll { now - it > HELD_BACK_MS + AROUND_MS }
        if (heldBack || expected) openings += now
    }

    private fun put(v: Boolean): Boolean {
        val changed = write(v)
        if (changed) { owed++; wroteAt = clock() }
        return changed
    }

    companion object {
        /** Android holds its word back for ten seconds from an add-on in the background. */
        const val HELD_BACK_MS = 10_000L
        /** So close to the opening it was the Karoo, whether it writes just before or after the page is told. */
        const val AROUND_MS = 2_000L
        /** Until then it can still be about our own write. */
        const val LATE_MS = 15_000L
        /** Too soon after a page for a hand on the Control Center: that was the Karoo itself. */
        const val OPENING_MS = 1_000L
    }
}
