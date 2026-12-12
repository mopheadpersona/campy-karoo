package local.karoo.campy

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * The add-on's screen on the Karoo: what it is doing, and the few switches. Also takes settings
 * from adb for the desk test, for example:
 *   adb shell am start -n local.karoo.campy/.MainActivity --es leversName "SR13" --es trainerName "KICKR"
 */
class MainActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private lateinit var gearPanel: GearPanel
    private lateinit var gearsPart: LinearLayout
    private lateinit var liveLine: TextView
    private lateinit var log: TextView
    private lateinit var workoutButton: Button
    private lateinit var leversButton: Button
    private lateinit var groupsetButton: Button
    private lateinit var deskButton: Button
    private lateinit var onButton: Button
    private lateinit var stepButton: Button
    private lateinit var buttonsStatus: TextView
    private lateinit var buttonsOn: Button
    private val slotButtons = HashMap<Slots.Slot, Pair<Button, TextView>>()
    private val leverButtons = HashMap<Levers.Slot, Pair<Button, TextView>>()
    private var titleKey: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        applyExtras(intent)
        setContentView(build())
        if (prefs.enabled) askBluetooth()           // the Smart Buttons need no Bluetooth
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyExtras(intent)
        refresh()
    }

    override fun onResume() { super.onResume(); main.post(refresher) }
    override fun onPause() { main.removeCallbacks(refresher); super.onPause() }

    private val refresher = object : Runnable {
        override fun run() { refresh(); main.postDelayed(this, 250) }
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
        e.getString("gears")?.let { prefs.enabled = it == "1" || it == "on"; Live.say("Virtual gears ${if (prefs.enabled) "on" else "off"}") }
        Live.actions?.settingsChanged()
    }

    private fun askBluetooth() {
        if (Build.VERSION.SDK_INT < 31) return
        val need = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 1)
    }

    private fun build(): View {
        fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val col = column().apply { setPadding(16, 16, 16, 16) }
        var into = col
        fun text(size: Float, bold: Boolean = false) = TextView(this).apply {
            textSize = size; setTextColor(Color.WHITE); if (bold) typeface = Typeface.DEFAULT_BOLD
        }
        fun heading(s: String) = into.addView(text(19f, true).apply { text = s; setPadding(0, 40, 0, 0) })
        /** A line of plain explanation, under a heading or under the button it belongs to. */
        fun about(s: String = "") = text(14f).apply {
            text = s; setTextColor(Color.rgb(190, 190, 190)); setPadding(10, 0, 10, 14)
        }.also { into.addView(it) }
        fun button(label: String, onClick: () -> Unit) = Button(this).apply {
            text = label; isAllCaps = false; setOnClickListener { onClick(); refresh() }
        }
        fun row(onClick: () -> Unit) = button("", onClick).also { into.addView(it) }

        col.addView(text(22f, true).apply { text = "Campy Karoo" })

        // On the trainer the gear comes first; everywhere else this is hidden.
        gearPanel = GearPanel(this)
        col.addView(gearPanel, LinearLayout.LayoutParams(-1, 230))
        liveLine = text(20f).apply { gravity = Gravity.CENTER }
        col.addView(liveLine)

        heading("Smart Buttons")
        about("The small button on each Campagnolo lever. Click, double click and long press each do " +
            "their own thing.\nTap a press to change what it does:")
        for (slot in Slots.all) slotButtons[slot] = row {
            val all = Action.entries
            prefs.setAction(slot, all[(all.indexOf(prefs.action(slot)) + 1) % all.size])
        } to about()
        buttonsOn = row { prefs.smartButtons = !prefs.smartButtons; Live.actions?.settingsChanged() }
        buttonsStatus = about()

        heading("Virtual gears on a trainer")
        onButton = row {
            prefs.enabled = !prefs.enabled
            if (prefs.enabled) askBluetooth()
            Live.actions?.settingsChanged()
        }
        about("On: in an Indoor profile the shift levers change virtual gears on a smart trainer. Any other " +
            "profile leaves the bike alone.")

        gearsPart = column()
        col.addView(gearsPart)
        into = gearsPart
        heading("Shift levers, indoors")
        about("With the trainer connected, the derailleur holds still and these change virtual gears. " +
            "The Smart Buttons then only send clicks.\nTap a button to change what it does:")
        for (slot in Levers.all) leverButtons[slot] = row {
            val all = Levers.CHOICES
            prefs.setLever(slot, all[(all.indexOf(prefs.lever(slot)) + 1) % all.size])
        } to about()

        heading("Trainer and workout")
        groupsetButton = row {
            prefs.leversName = if (prefs.leversName == Levers.ANY_DERAILLEUR) "" else Levers.ANY_DERAILLEUR
            Live.actions?.settingsChanged()
        }
        about("The Campagnolo derailleur to listen to. \"First one found\" remembers the one it connects to, so another bike's is never used. Tap to look again.")
        stepButton = row {
            val all = Gears.STEPS
            prefs.gearStep = all[(all.indexOf(prefs.gearStep) + 1) % all.size]
            Live.actions?.settingsChanged()
        }
        about("How much harder each gear is than the one before. Smaller steps make more gears. Every ride starts in a light one.")
        workoutButton = row {
            val all = Workouts.list(this)
            prefs.workout = all[(all.indexOf(prefs.workout) + 1) % all.size]
            Live.actions?.settingsChanged()
        }
        about("ERG blocks hold the watts for you. In free blocks, and without a workout, you shift.")
        leversButton = row { prefs.useLevers = !prefs.useLevers; Live.actions?.settingsChanged() }
        about("Off: the trainer is still steered, but the derailleur keeps shifting for real.")

        heading("Try it without a ride")
        val gearsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        gearsRow.addView(button("Gear −") { Live.actions?.shift(-1) }, LinearLayout.LayoutParams(0, -2, 1f))
        gearsRow.addView(button("Gear +") { Live.actions?.shift(1) }, LinearLayout.LayoutParams(0, -2, 1f))
        into.addView(gearsRow)
        about("The same as one press of a lever.")
        deskButton = row { Live.deskTest = !Live.deskTest; Live.actions?.settingsChanged() }
        about("On: acts as if an Indoor profile were chosen, until you choose an outdoor one.")

        into = col
        heading("Details")
        status = text(14f)
        col.addView(status)
        col.addView(text(13f).apply { text = "\nWhat happened (newest first):" })
        log = text(12f).apply { typeface = Typeface.MONOSPACE }
        col.addView(log)
        return ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(col) }
    }

    private fun refresh() {
        gearPanel.show(GearFace.now())
        val gearsShown = if (Live.active) View.VISIBLE else View.GONE
        gearPanel.visibility = gearsShown
        liveLine.visibility = gearsShown
        gearsPart.visibility = if (prefs.enabled) View.VISIBLE else View.GONE
        if (Live.active && Live.gearCount > 0) {
            liveLine.text = buildString {
                append(Live.mode)
                append("  ·  ${Live.powerW ?: "–"} W  ·  ${Live.cadence?.let { "%.0f".format(it) } ?: "–"} rpm")
                Live.virtualKmh?.let { append("  ·  %.1f km/h".format(it)) }
                Live.stepLeft?.let { append("\n${clock(it)} left  ${Live.next}") }
            }
        } else {
            liveLine.text = "connecting…"
        }
        buttonsStatus.text = buildString {
            appendLine("Reading presses: ${Live.buttons}")
            if (Live.buttonsNeed.isNotEmpty()) appendLine("To do once, from a computer:\n${Live.buttonsNeed}")
            if (Live.buttonSwitch.isNotEmpty()) appendLine(Live.buttonSwitch)
            if (Live.lastButton.isNotEmpty()) appendLine("Last press: ${Live.lastButton}")
        }.trim()
        buttonsOn.text = if (prefs.smartButtons) "Smart Buttons: on" else "Smart Buttons: off"
        for ((slot, v) in slotButtons) prefs.action(slot).let { v.first.text = "${slot.label}: ${it.label}"; v.second.text = it.about }
        for ((slot, v) in leverButtons) prefs.lever(slot).let { v.first.text = "${slot.label}: ${Levers.label(it)}"; v.second.text = Levers.about(it) }

        val bt = Build.VERSION.SDK_INT < 31 || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        status.text = buildString {
            if (Live.actions == null) appendLine("The add-on isn't running yet: open a ride profile once.")
            appendLine("Profile: ${Live.profile}${if (Live.indoor) " (indoor)" else ""}; ride ${Live.ride}")
            if (!prefs.enabled) return@buildString
            if (!bt) appendLine("Bluetooth not allowed yet: tap Allow when asked.")
            appendLine("Add-on: ${if (Live.active) "ON" else "off"}${if (Live.deskTest) " (desk test)" else ""}")
            appendLine("Trainer: ${Live.trainer}")
            appendLine("Levers: ${Live.levers}${if (prefs.leversName.isNotBlank()) " [\"${prefs.leversName}\"]" else ""}")
            if (Live.lastLevers.isNotEmpty()) appendLine("   last message: ${Live.lastLevers}")
            appendLine("Gear ${Live.gear} of ${Live.gearCount}, ratio %.2f (real %d/%d = %.2f)".format(Live.ratio, prefs.chainring, prefs.cog, prefs.chainring.toDouble() / prefs.cog))
            appendLine("Now: ${Live.mode}${Live.stepLeft?.let { ", ${clock(it)} left" } ?: ""} ${Live.next}")
            appendLine("Workout: ${Live.workout}")
            appendLine("Trainer reads: ${Live.powerW ?: "–"} W, ${Live.cadence?.let { "%.0f".format(it) } ?: "–"} rpm, ${Live.trainerKmh?.let { "%.1f".format(it) } ?: "–"} km/h" +
                (Live.virtualKmh?.let { " (virtual %.1f km/h)".format(it) } ?: ""))
            if (Live.sim.isNotEmpty() && Live.mode == "FREE") appendLine("Sent: ${Live.sim}")
            if (Live.check.isNotEmpty()) appendLine("Check: ${Live.check}, trainer weight now ${prefs.trainerKg} kg")
        }
        if (titleKey != prefs.workout) { titleKey = prefs.workout; workoutButton.text = "Workout: ${Workouts.title(this, prefs.workout)}" }
        stepButton.text = "Gear step: ${prefs.gearStep} %"
        leversButton.text = if (prefs.useLevers) "Levers as gears: on" else "Levers as gears: off"
        groupsetButton.text = "Groupset: " + when (prefs.leversName) { "" -> "none"; Levers.ANY_DERAILLEUR -> "first one found"; else -> prefs.leversName }
        onButton.text = if (prefs.enabled) "Virtual gears: on in Indoor profiles" else "Virtual gears: switched off"
        deskButton.text = if (Live.deskTest) "Desk test: on (acts as if Indoor)" else "Desk test: off"
        log.text = Live.recent().joinToString("\n")
    }
}
