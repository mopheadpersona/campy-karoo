package local.karoo.campy

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The add-on's screen on the Karoo, four pages: what the Smart Buttons do, the groupset's gear and
 * batteries, the virtual gears, and whether everything is set up. A Smart Button pressed while it is open lights up in the picture
 * and does nothing else.
 *
 * It also takes settings from adb, for example:
 *   adb shell am start -n local.karoo.campy/.MainActivity --es leversName "SR13" --es trainerName "KICKR"
 */
class MainActivity : Activity() {
    private enum class Page(val label: String, val icon: String) {
        BUTTONS("Buttons", Icons.BUTTONS), BIKE("Bike", Icons.BIKE), GEARS("Gears", Icons.GEARS), SETUP("Set-up", Icons.CHECKS)
    }

    /** One thing to choose in a list. */
    private class Choice(val group: String, val icon: String, val label: String, val about: String, val chosen: Boolean, val choose: () -> Unit)

    private val main = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs
    private lateinit var kit: Kit
    private lateinit var frame: FrameLayout
    private var page = Page.BUTTONS
    /** The list lying over the page, if one is open. */
    private var sheet: View? = null
    /** What is brought up to date again and again, for the page and for the list over it. */
    private val pageWatch = ArrayList<() -> Unit>()
    private val sheetWatch = ArrayList<() -> Unit>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        Live.remember(prefs)
        if (savedInstanceState == null) applyExtras(intent)     // not again when Android rebuilds the screen
        kit = Kit(this, Look(night = nightWanted ?: GearArt.night(this)))
        savedInstanceState?.getString("page")?.let { page = Page.valueOf(it) }
        window.statusBarColor = kit.look[Tone.PAGE]
        @Suppress("DEPRECATION")
        if (!kit.look.night) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        frame = FrameLayout(this).apply { setBackgroundColor(kit.look[Tone.PAGE]) }
        setContentView(frame)
        showPage()
        if (prefs.enabled) askBluetooth()           // the Smart Buttons need no Bluetooth
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("page", page.name)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val before = nightWanted
        applyExtras(intent)
        if (nightWanted != before) recreate() else showPage()
    }

    override fun onResume() {
        super.onResume()
        Live.screenOpen = true
        main.post(refresher)
    }

    override fun onPause() {
        Live.screenOpen = false
        main.removeCallbacks(refresher)
        super.onPause()
    }

    private val refresher = object : Runnable {
        override fun run() {
            // A copy: one of them may open another list.
            (if (sheet == null) pageWatch else sheetWatch).toList().forEach { it() }
            main.postDelayed(this, 100)
        }
    }

    /** The Karoo's upper keys turn the pages, as on its own screens; the lower left one goes back. */
    override fun onKeyDown(code: Int, event: KeyEvent): Boolean {
        val by = when (code) { KeyEvent.KEYCODE_NAVIGATE_PREVIOUS -> -1; KeyEvent.KEYCODE_NAVIGATE_NEXT -> 1; else -> return super.onKeyDown(code, event) }
        if (sheet == null) turnTo(Page.entries[(page.ordinal + by + Page.entries.size) % Page.entries.size])
        return true
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (sheet != null) closeSheet() else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun applyExtras(i: Intent?) {
        val e = i?.extras ?: return
        e.getString("leversName")?.let { prefs.leversName = it; Live.say("Levers name set: \"$it\"") }
        e.getString("trainerName")?.let { prefs.trainerName = it; Live.say("Trainer name set: \"$it\"") }
        e.getString("profileHas")?.let { prefs.profileHas = it; Live.say("Profile filter set: \"$it\"") }
        e.getString("chainring")?.toIntOrNull()?.let { prefs.chainring = it }
        e.getString("cog")?.toIntOrNull()?.let { prefs.cog = it }
        e.getString("trainerKg")?.toFloatOrNull()?.let { prefs.trainerKg = it; Live.say("Trainer weight set: $it kg") }
        e.getString("riderKg")?.toFloatOrNull()?.let { prefs.riderKg = it }
        e.getString("bikeKg")?.toFloatOrNull()?.let { prefs.bikeKg = it }
        e.getString("deskTest")?.let { Live.deskTest = it == "1" || it == "on" }
        e.getString("gearStep")?.toIntOrNull()?.let { prefs.gearStep = it }
        e.getString("workout")?.let { prefs.workout = it; Live.say("Workout set: \"$it\"") }
        if (BuildConfig.DEBUG) e.getString("look")?.let { nightWanted = when (it) { "night" -> true; "day" -> false; else -> null } }
        e.getString("gears")?.let { prefs.enabled = it == "1" || it == "on"; Live.say("Virtual gears ${if (prefs.enabled) "on" else "off"}") }
        Live.actions?.settingsChanged()
    }

    private fun bluetoothAllowed() = GattLink.permitted(this)

    private fun askBluetooth() { if (!bluetoothAllowed()) requestPermissions(GattLink.PERMISSIONS, 1) }

    // ---------------------------------------------------------------- the pages

    private fun turnTo(p: Page) {
        page = p
        showPage()
    }

    private fun showPage() {
        sheet = null
        sheetWatch.clear()
        pageWatch.clear()
        frame.removeAllViews()
        val all = kit.column()
        val body = when (page) {
            Page.BUTTONS -> buttonsPage()
            Page.BIKE -> bikePage()
            Page.GEARS -> scrolling(gearsPage())
            Page.SETUP -> scrolling(setupPage())
        }
        all.add(kit, body, h = 0, share = 1f)
        all.add(kit, tabs(), h = 72)
        frame.addView(all)
        pageWatch.toList().forEach { it() }
    }

    private fun scrolling(v: View) = ScrollView(this).apply { isVerticalScrollBarEnabled = false; isFocusable = false; addView(v) }

    private fun tabs(): View {
        val row = kit.row().apply { setBackgroundColor(kit.look[Tone.CARD]) }
        for (p in Page.entries) {
            val tone = if (p == page) Tone.ACCENT else Tone.SOFT
            val tab = kit.column().apply {
                gravity = Gravity.CENTER
                contentDescription = p.label
                background = kit.plate(radius = 0, touch = true)
                setOnClickListener { turnTo(p) }
                isFocusable = false
            }
            tab.add(kit, kit.icon(p.icon, tone), w = 32, h = 32)
            tab.add(kit, kit.text(20, tone, bold = p == page, says = p.label), w = WRAP)
            row.add(kit, tab, w = 0, h = FILL, share = 1f)
        }
        return row
    }

    /** The handlebar, and under it what each press of the left and the right button does. */
    private fun buttonsPage(): View {
        val col = kit.column()
        val bar = HandlebarView(this, kit.look)
        col.add(kit, bar, h = Shapes.BAR_HEIGHT.toInt())
        for (press in Press.entries) col.add(kit, table(press.label, Slots.find(left = true, press), Slots.find(left = false, press), PressView(this, kit.look, press)) { slot, cell ->
            val a = prefs.action(slot)
            val lit = Live.lastPress?.let { it.slot == slot && fresh(it.atUp) } ?: false
            cell.setOnClickListener { chooseAction(slot) }
            Shown(slot.label, Icons.of(a), a.label, Tone.ACCENT, a == Action.NONE, lit)
        }, above = 8)
        val hint = kit.text(21, Tone.SOFT).apply {
            gravity = Gravity.CENTER
            setOnClickListener { if (!Live.hearing.ok) turnTo(Page.SETUP) }
        }
        col.add(kit, hint, h = 0, share = 1f, beside = 12)
        pageWatch += {
            val last = Live.lastPress?.takeIf { fresh(it.atUp) }
            Live.lastPress?.let { bar.pressed(it.slot.left, it.atUp) }
            bar.heard = Live.hearing.ok
            when {
                last != null -> hint.says("${last.slot.label}: heard at ${last.at}", Tone.OK)
                Live.hearing.ok && Live.groupset == Groupset.SEARCHING -> hint.says("Looking for the groupset. Move the bike a little to wake it.", Tone.SOFT)
                Live.hearing.ok && Live.groupset == Groupset.AWAY -> hint.says("The groupset isn't connected. Open the Ride screen and move the bike, then come back.", Tone.SOFT)
                Live.hearing.ok && Live.groupset == Groupset.MISSING -> hint.says("No groupset paired with the Karoo: see Set-up", Tone.WARN)
                Live.hearing.ok -> hint.says("Tap a field to change it. Press a Smart Button and it lights up here.", Tone.SOFT)
                else -> hint.says("${Live.hearing.short}: see Set-up", Tone.WARN)
            }
        }
        return col
    }

    /** The groupset: its parts with their batteries, and the gear the chain is in. */
    private fun bikePage(): View {
        val col = kit.column()
        val whole = FrameLayout(this)
        // Under the picture, which lets a tap through: the gear, to choose the cassette and the chainrings.
        val gear = View(this).apply { background = kit.plate(Tone.PAGE, touch = true); isFocusable = false; setOnClickListener { chooseCassette() } }
        val bike = BikeView(this, kit.look)
        whole.addView(gear)
        whole.addView(bike)
        col.add(kit, whole, h = BikeArt.HEIGHT)
        val hint = kit.text(20, Tone.SOFT).apply { gravity = Gravity.CENTER }
        col.add(kit, hint, h = 0, share = 1f, beside = 8)
        var at: List<Int>? = null
        pageWatch += {
            val f = BikeFace.now()
            bike.show(f)
            if (at != BikeArt.gearAt(f)) BikeArt.gearAt(f).let { (l, t, r, b) ->
                at = BikeArt.gearAt(f)
                gear.layoutParams = FrameLayout.LayoutParams(kit.px(r - l), kit.px(b - t)).apply { leftMargin = kit.px(l); topMargin = kit.px(t) }
            }
            gear.contentDescription = "Gear ${f.number}: choose the cassette"
            val (says, warns) = BikeFace.hint(f, Live.charges, Live.groupset, System.currentTimeMillis())
            hint.says(says, if (warns) Tone.WARN else Tone.SOFT)
        }
        return col
    }

    /** The virtual gears: what the levers do, and the trainer and the workout. */
    private fun gearsPage(): View {
        val col = kit.column().apply { setPadding(0, kit.px(4), 0, kit.px(14)) }
        toggle(col, "Virtual gears", "In an Indoor profile the shift levers change virtual gears on a smart trainer. Any other profile leaves the bike alone.", { prefs.enabled }) {
            prefs.enabled = !prefs.enabled
            if (prefs.enabled) askBluetooth()
            Live.actions?.settingsChanged()
            showPage()
        }
        val waits = kit.text(22, Tone.WARN).apply { gravity = Gravity.CENTER }
        col.add(kit, waits, above = 10, beside = 12)
        pageWatch += {
            waits.visibility = if (Live.shiftsIn > 0) View.VISIBLE else View.GONE
            if (Live.shiftsIn > 0) waits.says("The derailleur shifts for real again in ${Live.shiftsIn} s")
        }
        if (prefs.enabled) gearNow(col)
        val levers = LeversView(this, kit.look)
        col.add(kit, levers, h = LeversView.HEIGHT, above = 10)
        pageWatch += { Live.lastLever?.let { if (fresh(it.atUp)) levers.pressed(it) } }
        if (!prefs.enabled) return col

        for (thumb in listOf(false, true)) {
            val (left, right) = Levers.all.filter { it.thumb == thumb }.sortedByDescending { it.left }
            val tone = if (thumb) Tone.SECOND else Tone.ACCENT
            val name = kit.text(21, tone, bold = true, says = if (thumb) "thumb" else "paddle").apply { gravity = Gravity.CENTER }
            col.add(kit, table(name.text.toString(), left, right, name) { slot, cell ->
                val by = prefs.lever(slot)
                val lit = Live.lastLever?.let { it.slot == slot && fresh(it.atUp) } ?: false
                cell.setOnClickListener { chooseGears(slot) }
                Shown(slot.label, Icons.gears(by), Levers.label(by), tone, by == 0, lit)
            }, above = 8)
        }
        about(col, "With the trainer connected the derailleur holds still, and for one minute after. The Smart Buttons only send clicks then.")

        item(col, { "Workout" }, { workoutTitle() }) { chooseWorkout() }
        item(col, { "Gear step: ${prefs.gearStep} %" }, { "How much harder each gear is than the one before." }) { chooseStep() }
        item(col, { "Groupset" }, { groupsetTitle() }) { chooseGroupset() }
        toggle(col, "Levers change gears", "Off: the trainer is still steered, but the derailleur keeps shifting for real.", { prefs.useLevers }) {
            prefs.useLevers = !prefs.useLevers
            Live.actions?.settingsChanged()
        }
        toggle(col, "Desk test", "Acts as if an Indoor profile were chosen, until you choose or start an outdoor one.", { Live.deskTest }) {
            Live.deskTest = !Live.deskTest
            Live.actions?.settingsChanged()
        }
        return col
    }

    /** What the gears are doing, while an Indoor profile is on: the picture of the data field, and two buttons to try them. */
    private fun gearNow(col: LinearLayout) {
        val part = kit.column()
        val panel = GearPanel(this)
        part.add(kit, panel, h = 210)
        val now = kit.text(22).apply { gravity = Gravity.CENTER }
        part.add(kit, now, above = 4, beside = 10)
        val keys = kit.row()
        for ((label, by) in listOf("Easier" to -1, "Harder" to 1)) {
            val key = kit.text(26, Tone.ACCENT, bold = true, says = label).apply {
                gravity = Gravity.CENTER
                background = kit.plate(touch = true)
                setOnClickListener { Live.actions?.shift(by) }
                isFocusable = false
            }
            keys.add(kit, key, w = 0, h = 72, share = 1f, beside = 6)
        }
        part.add(kit, keys, above = 8, beside = 6)
        col.add(kit, part, above = 10)
        pageWatch += {
            part.visibility = if (Live.active) View.VISIBLE else View.GONE
            panel.show(GearFace.now())
            now.says(buildString {
                append("${Live.powerW ?: "–"} W  ·  ${Live.cadence?.let { "%.0f".format(it) } ?: "–"} rpm")
                Live.virtualKmh?.let { append("  ·  %.1f km/h".format(it)) }
                Live.stepLeft?.let { append("\n${clock(it)} left  ${Live.next}") }
            })
        }
    }

    /** What works and what is missing. */
    private fun setupPage(): View {
        val col = kit.column().apply { setPadding(0, kit.px(4), 0, kit.px(14)) }
        Live.newVersion?.let { new -> item(col, { "Version ${new.name} is out" }, { listOf(new.news, "Tap here, then Campy Karoo, Update.").filter { it.isNotEmpty() }.joinToString("\n") }) { openExtensions() } }
        toggle(col, "Smart Buttons", "The small round button on the inside of each Campagnolo lever.", { prefs.smartButtons }) {
            prefs.smartButtons = !prefs.smartButtons
            Live.actions?.settingsChanged()
        }
        check(col, { if (Live.hearing.ok) Icons.TICK else Icons.ALARM }, { if (Live.hearing.ok) "The buttons are heard" else Live.hearing.short }, {
            when (Live.hearing) {
                Hearing.LISTENING -> "Press one: it shows below, and lights up on the Buttons page."
                Hearing.NOT_ALLOWED -> "${Live.hearing.about} With the Karoo on its cable:\n" +
                    if (!Live.mayReadLog) "${grant("READ_LOGS")}\nThen restart the Karoo." else grant("WRITE_SECURE_SETTINGS")
                else -> Live.hearing.about
            }
        })
        fun low() = BikeFace.now().low
        check(col, { if (Live.groupset == Groupset.MISSING || low() != null) Icons.ALARM else if (Live.groupset == Groupset.HERE) Icons.TICK else Icons.INFO }, {
            when (Live.groupset) {
                Groupset.HERE -> "Groupset connected"
                Groupset.AWAY -> "Groupset not connected"
                Groupset.MISSING -> "No groupset paired"
                else -> "Looking for the groupset"
            }
        }, {
            when (Live.groupset) {
                Groupset.HERE -> low()?.let { "${it.label}: ${it.cure}." } ?: "The page Bike shows its gear and its batteries."
                Groupset.MISSING -> "On the Karoo: Sensors, +. It shows as \"Drivetrain\"."
                Groupset.AWAY -> "The Karoo only looks for it when the Ride screen opens. Open that, move the bike a little, and come back."
                else -> "Move the bike a little to wake it. In the Karoo's Sensors it is called \"Drivetrain\"."
            }
        })
        check(col, { if (Live.maySwitch) Icons.TICK else Icons.INFO }, { if (Live.maySwitch) "Rain Lock and Battery Save allowed" else "Rain Lock and Battery Save" }, {
            if (Live.maySwitch) "The buttons may switch both." else "To switch them with a button, allow it once from a computer:\n${grant("WRITE_SECURE_SETTINGS")}"
        })
        check(col, { if (Live.lastPress != null) Icons.TICK else Icons.INFO }, { "Last press" }, {
            Live.lastPress?.let { "${it.slot.label} at ${it.at}: ${it.action.label}" } ?: "None yet. In MyCampy the Smart Buttons must be set to \"ANT Shifting Profile\"."
        })
        if (prefs.enabled) {
            check(col, { if (bluetoothAllowed()) Icons.TICK else Icons.ALARM }, { "Bluetooth" }, { if (bluetoothAllowed()) "Allowed, for the virtual gears." else "Not allowed yet: tap here, then Allow." + if (Build.VERSION.SDK_INT < 31) " This Android asks for the location instead." else "" }, ::askBluetooth)
            check(col, { if (Live.active && Live.trainerReady) Icons.TICK else Icons.INFO }, { "Trainer" }, { if (Live.active) Live.trainer else "Off outside Indoor profiles." })
            check(col, { if (Live.active && Live.leversReady) Icons.TICK else Icons.INFO }, { "Levers as gears" }, {
                if (Live.shiftsIn > 0) "Let go. They shift for real again in ${Live.shiftsIn} s." else if (Live.active) Live.levers else "Off outside Indoor profiles: they shift for real."
            })
        }
        toggle(col, "Tell about new versions", "Once a day the add-on asks GitHub whether there is one. Nothing else is sent.", { prefs.updates }) { prefs.updates = !prefs.updates }
        heading(col, "What happened")
        val log = kit.text(19, Tone.SOFT).apply { typeface = Typeface.MONOSPACE }
        col.add(kit, log, above = 6, beside = 16)
        pageWatch += {
            log.says("Profile ${Live.profile}${if (Live.indoor) " (indoor)" else ""}, ride ${Live.ride}\n\n" + details() + Live.recent().joinToString("\n"))
        }
        about(col, "Campy Karoo ${Version.installed(this).name}. Not made by Campagnolo or Hammerhead.")
        return col
    }

    private fun openExtensions() = try { startActivity(Intent(Updates.EXTENSIONS)) } catch (e: ActivityNotFoundException) { Live.say("Open Extensions among the Karoo's apps") }

    private fun grant(permission: String) = "adb shell pm grant $packageName android.permission.$permission"

    /** The trainer's numbers, to check the virtual gears by. */
    private fun details() = if (!Live.active) "" else buildString {
        appendLine("Gear ${Live.gear} of ${Live.gearCount}, ratio %.2f (real %d/%d)".format(Live.ratio, prefs.chainring, prefs.cog))
        appendLine("Now ${Live.mode} ${Live.next}")
        appendLine("Trainer ${Live.powerW ?: "–"} W, ${Live.trainerKmh?.let { "%.1f".format(it) } ?: "–"} km/h")
        if (Live.sim.isNotEmpty() && Live.mode == "FREE") appendLine("Sent ${Live.sim}")
        if (Live.check.isNotEmpty()) appendLine("Check ${Live.check}, trainer weight ${prefs.trainerKg} kg")
        if (Live.lastLevers.isNotEmpty()) appendLine("Levers' last message ${Live.lastLevers}")
        appendLine()
    }

    // ---------------------------------------------------------------- lists to choose from

    /** What a press of a Smart Button should do. Another press on the bike changes to that one. */
    private fun chooseAction(slot: Slots.Slot, pressedAt: Long = 0L) {
        val now = prefs.action(slot)
        val lever = LeverView(this, kit.look, slot, now).apply { pressed(pressedAt) }
        openSheet("${slot.side} button, ${slot.press.label}", lever, LeverView.HEIGHT, Action.entries.map { a ->
            Choice(a.group, Icons.of(a), a.label, if (a.needsSettings && !Live.maySwitch) "${a.about} Not allowed yet: see Set-up." else a.about, a == now) { prefs.setAction(slot, a) }
        })
        val opened = SystemClock.elapsedRealtime()
        var seen = 0L
        sheetWatch += {
            Live.lastPress?.takeIf { it.atUp > opened && it.atUp != seen }?.let {
                seen = it.atUp
                if (it.slot != slot) chooseAction(it.slot, it.atUp) else lever.pressed(it.atUp)
            }
        }
    }

    private fun chooseGears(slot: Levers.Slot) {
        val picture = LeversView(this, kit.look, only = slot)
        openSheet(slot.label, picture, LeversView.HEIGHT, Levers.CHOICES.map { by ->
            Choice("", Icons.gears(by), Levers.label(by), Levers.about(by), by == prefs.lever(slot)) { prefs.setLever(slot, by) }
        })
    }

    /** The cassette, and then the chainrings: with both the gear can be told in teeth. */
    private fun chooseCassette() {
        val (gravel, road) = Gearing.CASSETTES.keys.partition { it in Gearing.GRAVEL }
        val all = (if (BikeFace.now().gravel) gravel + road else road + gravel) + Gearing.OTHER
        openSheet("Your cassette", null, 0, all.map { name ->
            val teeth = Gearing.CASSETTES[name]
            Choice(if (teeth == null) "Something else" else if (name in gravel) "Super Record X, Record X" else "Super Record 13, Record 13",
                if (teeth == null) Icons.NOTHING else Icons.GEARS, if (teeth == null) "Another one" else name,
                teeth?.let { "${it.take(4).joinToString(" ")} … ${it.takeLast(5).joinToString(" ")}" } ?: "The gear is counted then: 4/13.", name == prefs.cassette) {
                prefs.cassette = name
                Live.remember(prefs)
                if (teeth != null) main.post { chooseRings() }
            }
        })
    }

    private fun chooseRings() {
        val one = Gearing.SINGLES.map { it to "One chainring" }
        val two = Gearing.DOUBLES.map { it to "Two chainrings" }
        // First what fits: a front derailleur that was heard of, or none.
        val all = (if (Part.FRONT in Live.charges.of) two + one else one + two) + (Gearing.OTHER to "Something else")
        openSheet("Your chainrings", null, 0, all.map { (name, group) ->
            Choice(group, if (name == Gearing.OTHER) Icons.NOTHING else Icons.BUTTONS, if (name == Gearing.OTHER) "Another size" else name,
                if (name == Gearing.OTHER) "Only the cog is told then: 17T." else "${name.replace("/", " and ")} teeth", name == prefs.rings) {
                prefs.rings = name
                Live.remember(prefs)
            }
        })
    }

    private fun chooseStep() = openSheet("Gear step", null, 0, Gears.STEPS.map { step ->
        Choice("", Icons.HARDER, "$step %", "${Gears(step).count} gears" + if (step == Gears.DEFAULT_STEP) ", the usual choice" else "", step == prefs.gearStep) {
            prefs.gearStep = step
            Live.actions?.settingsChanged()
        }
    })

    private fun chooseWorkout() = openSheet("Workout", null, 0, Workouts.list(this).map { key ->
        Choice("", Icons.GEARS, Workouts.title(this, key), if (key.isEmpty()) "You shift all the time." else "ERG blocks hold the watts for you; in free blocks you shift.", key == prefs.workout) {
            prefs.workout = key
            Live.actions?.settingsChanged()
        }
    })

    private fun chooseGroupset() = openSheet("Groupset", null, 0, listOf(
        Triple(Levers.ANY_DERAILLEUR, "The first one found", "It is remembered by its name, so another bike's is never used."),
        Triple("", "None", "The derailleur is left alone; steer the gears here or with the Karoo's own buttons."),
        Triple(prefs.leversName, prefs.leversName, "The one in use."),
    ).distinctBy { it.first }.map { (name, label, about) ->
        Choice("", if (name.isEmpty()) Icons.NOTHING else Icons.BUTTONS, label, about, name == prefs.leversName) {
            prefs.leversName = name
            Live.actions?.settingsChanged()
        }
    })

    private fun groupsetTitle() = when (prefs.leversName) {
        "" -> "None"
        Levers.ANY_DERAILLEUR -> "The first one found"
        else -> prefs.leversName
    }

    private var workoutShown: Pair<String, String>? = null
    private fun workoutTitle(): String {
        val key = prefs.workout
        return (workoutShown?.takeIf { it.first == key } ?: (key to Workouts.title(this, key)).also { workoutShown = it }).second
    }

    private fun openSheet(title: String, picture: View?, height: Int, choices: List<Choice>) {
        sheet?.let { frame.removeView(it) }
        sheetWatch.clear()
        val all = kit.column().apply { setBackgroundColor(kit.look[Tone.PAGE]); isClickable = true }
        val top = kit.row().apply {
            contentDescription = "Back"
            background = kit.plate(Tone.PAGE, radius = 0, touch = true)
            setOnClickListener { closeSheet() }
            isFocusable = false
        }
        top.add(kit, kit.icon(Icons.BACK, Tone.ACCENT), w = 34, h = 34, beside = 12)
        top.add(kit, kit.text(28, bold = true, says = title), w = 0, share = 1f)
        all.add(kit, top, h = 62)
        if (picture != null) all.add(kit, picture, h = height)
        val col = kit.column().apply { setPadding(0, 0, 0, kit.px(14)) }
        val list = scrolling(col)
        var group = ""
        for (c in choices) {
            if (c.group != group) { group = c.group; heading(col, group) }
            val row = line(col, { closeSheet(c.choose) })
            row.add(kit, kit.icon(c.icon, if (c.chosen) Tone.OK else Tone.ACCENT), w = 42, h = 42, beside = 14)
            words(row, { c.label }, { c.about }, sheetWatch)
            if (c.chosen) {
                row.add(kit, kit.icon(Icons.TICK, Tone.OK), w = 36, h = 36, beside = 12)
                list.post { list.scrollTo(0, row.top - kit.px(150)) }       // in sight, with what comes before it
            }
        }
        all.add(kit, list, h = 0, share = 1f)
        frame.addView(all)
        sheet = all
        sheetWatch.toList().forEach { it() }
    }

    private fun closeSheet(then: () -> Unit = {}) {
        then()
        sheet?.let { frame.removeView(it) }
        sheet = null
        sheetWatch.clear()
        pageWatch.toList().forEach { it() }
    }

    // ---------------------------------------------------------------- pieces

    private class Shown(val what: String, val icon: String, val label: String, val tone: Tone, val quiet: Boolean, val lit: Boolean)

    /** Left, what it is about, right: two fields that show and change what a button does. */
    private fun <S> table(name: String, left: S, right: S, middle: View, look: (S, View) -> Shown): View {
        val row = kit.row()
        middle.contentDescription = name
        fun cell(slot: S) = ActionCell(this, kit.look).also { cell ->
            cell.isFocusable = false
            var lit: Boolean? = null
            pageWatch += {
                val s = look(slot, cell)
                if (cell.show(s.icon, s.label, s.tone, s.quiet, s.lit)) cell.contentDescription = "${s.what}: ${s.label}"
                if (lit != s.lit) { lit = s.lit; cell.background = kit.plate(edge = if (s.lit) Tone.OK else null, touch = true) }
            }
        }
        row.add(kit, cell(left), w = 0, h = CELL, share = 1f, beside = 10)
        row.add(kit, middle, w = 78, h = if (middle is PressView) CELL else WRAP)
        row.add(kit, cell(right), w = 0, h = CELL, share = 1f, beside = 10)
        return row
    }

    private fun heading(col: LinearLayout, says: String) = col.add(kit, kit.text(22, Tone.SOFT, bold = true, says = says), above = 18, beside = 16)

    private fun about(col: LinearLayout, says: String) = col.add(kit, kit.text(21, Tone.SOFT, says = says), above = 10, beside = 16)

    /** A card across the page. */
    private fun line(col: LinearLayout, tap: (() -> Unit)?): LinearLayout {
        val row = kit.row().apply {
            background = kit.plate(touch = tap != null)
            setPadding(0, kit.px(12), 0, kit.px(12))
            minimumHeight = kit.px(80)
            if (tap != null) setOnClickListener { tap() }
            isFocusable = false
        }
        col.add(kit, row, above = 8, beside = 10)
        return row
    }

    private fun words(row: LinearLayout, title: () -> String, about: () -> String, watch: ArrayList<() -> Unit>, beside: Int = 0) {
        val col = kit.column()
        val t = kit.text(26, bold = true)
        val a = kit.text(21, Tone.SOFT)
        col.add(kit, t)
        col.add(kit, a)
        row.add(kit, col, w = 0, share = 1f, beside = beside)
        watch += { t.says(title()); a.says(about()) }
    }

    /** Something with a value; a tap opens a list to change it. */
    private fun item(col: LinearLayout, title: () -> String, value: () -> String, tap: () -> Unit) {
        val row = line(col, tap)
        words(row, title, value, pageWatch, beside = 16)
        row.add(kit, kit.icon(Icons.ON, Tone.ACCENT), w = 28, h = 28, beside = 12)
    }

    private fun toggle(col: LinearLayout, title: String, about: String, on: () -> Boolean, tap: () -> Unit) {
        val switch = SwitchView(this, kit.look)
        val row = line(col, tap)
        words(row, { title }, { about }, pageWatch, beside = 16)
        row.add(kit, switch, w = 68, h = 38, beside = 14)
        pageWatch += {
            switch.on = on()
            row.contentDescription = "$title: ${if (switch.on) "on" else "off"}"
        }
    }

    /** Only when it is new: setting the same text again would paint the page again. */
    private fun TextView.says(s: String, tone: Tone? = null) {
        if (s == text.toString()) return
        text = s
        if (tone != null) setTextColor(kit.look[tone])
    }

    private fun check(col: LinearLayout, icon: () -> String, title: () -> String, about: () -> String, tap: (() -> Unit)? = null) {
        val row = line(col, tap)
        val sign = kit.icon(Icons.INFO, Tone.SOFT)
        row.add(kit, sign, w = 38, h = 38, beside = 14)
        words(row, title, about, pageWatch)
        pageWatch += {
            sign.icon = icon()
            sign.tone = when (sign.icon) { Icons.TICK -> Tone.OK; Icons.ALARM -> Tone.WARN; else -> Tone.SOFT }
        }
    }

    private fun fresh(atUp: Long) = SystemClock.elapsedRealtime() - atUp < Glow.LASTS

    companion object {
        /** Day or night whatever the Karoo's Dark Mode says, to check both looks (test builds only). */
        private var nightWanted: Boolean? = null
        private const val CELL = 104
    }
}
