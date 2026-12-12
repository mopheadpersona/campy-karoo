package local.karoo.campy

import java.io.File
import java.io.Writer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A line a second of what the trainer was told and what it did, in a .csv file per session on the
 * Karoo itself, to tune the gears afterwards: the Karoo's own log drops our lines within minutes
 * and nobody rides on a USB cable. Only the newest [keep] files stay. Never sent anywhere.
 */
class RideLog(private val folder: File, private val keep: Int = 20, private val now: () -> Date = { Date() }) {
    private var out: Writer? = null
    private var lines = 0
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun add(values: List<Any?>) {
        val w = out ?: open().also { out = it }
        w.write((listOf(clock.format(now())) + values.map { text(it) }).joinToString(",") + "\n")
        if (++lines % 10 == 0) w.flush()
    }

    fun close() {
        out?.close()
        out = null
    }

    private fun text(v: Any?) = when (v) { null -> ""; is Double -> String.format(Locale.US, "%.2f", v); else -> v.toString() }

    private fun open(): Writer {
        folder.mkdirs()
        folder.listFiles { f -> f.name.endsWith(".csv") }.orEmpty().sortedBy { it.name }.dropLast(keep - 1).forEach { it.delete() }
        val file = File(folder, SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(now()) + ".csv")
        lines = 0
        return file.bufferedWriter().apply { write(HEADER + "\n") }
    }

    companion object {
        const val HEADER = "time,target_w,gear,factor,trainer_kmh,rpm,trainer_w,model_w,grade,cw"
    }
}
