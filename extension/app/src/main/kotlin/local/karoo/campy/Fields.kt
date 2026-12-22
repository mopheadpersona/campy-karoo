package local.karoo.campy

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.RemoteViews
import io.hammerhead.karooext.extension.DataTypeImpl
import io.hammerhead.karooext.internal.Emitter
import io.hammerhead.karooext.internal.ViewEmitter
import io.hammerhead.karooext.models.DataPoint
import io.hammerhead.karooext.models.DataType
import io.hammerhead.karooext.models.ShowCustomStreamState
import io.hammerhead.karooext.models.StreamState
import io.hammerhead.karooext.models.UpdateGraphicConfig
import io.hammerhead.karooext.models.UpdateNumericConfig
import io.hammerhead.karooext.models.ViewConfig
import timber.log.Timber

/**
 * Plain number fields, drawn by the Karoo itself like its own: the virtual gear, the ERG target,
 * the time left in the block and in the workout, and the speed in the virtual gear. Twice a second from [Live].
 */
class NumberField(
    extension: String,
    typeId: String,
    private val format: String? = null,
    private val empty: String? = null,
    private val value: () -> Double?,
) : DataTypeImpl(extension, typeId) {
    /**
     * [format] = the Karoo's own field to look like: times show as minutes and seconds that way.
     * [empty] = what to say while there is no value, instead of the Karoo's "No Sensor".
     */
    override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
        if (format != null) emitter.onNext(UpdateNumericConfig(formatDataTypeId = format))
        // Without a colour the Karoo 3 draws the text invisibly (seen 12.12.2026).
        if (empty == null) return
        val main = Handler(Looper.getMainLooper())
        // Sent once it was replaced by the Karoo's "No Sensor" as soon as the stream said there is
        // no value (first workout, 20.12.2026): so it is said again for as long as that is so. And it
        // stays on the field over any value until it is taken back (22.12.2026).
        var said: Boolean? = null            // not known: an earlier run of the add-on may have left it there
        var ticks = 0
        val say = object : Runnable {
            override fun run() {
                val nothing = current() == null
                if (nothing != said) ticks = 0       // the stream's "no value" may come after it and wipe it: said three times
                if (nothing && (ticks < 3 || ticks % 4 == 0)) emitter.onNext(ShowCustomStreamState(empty, if (GearArt.night(context)) Color.WHITE else Color.BLACK))
                else if (!nothing && said != false) emitter.onNext(ShowCustomStreamState(null, null))
                said = nothing
                ticks++
                main.postDelayed(this, 500)
            }
        }
        main.post(say)
        emitter.setCancellable { main.removeCallbacks(say) }
    }

    private fun current() = if (Live.active) value() else null

    override fun startStream(emitter: Emitter<StreamState>) {
        val main = Handler(Looper.getMainLooper())
        var saidNothing = false
        val tick = object : Runnable {
            override fun run() {
                val v = current()
                // "Not available" only once: each one wipes the [empty] text off the field.
                if (v != null) emitter.onNext(StreamState.Streaming(DataPoint(dataTypeId, mapOf(DataType.Field.SINGLE to v))))
                else if (!saidNothing) emitter.onNext(StreamState.NotAvailable)
                saidNothing = v == null
                main.postDelayed(this, 500)
            }
        }
        main.post(tick)
        emitter.setCancellable { main.removeCallbacks(tick) }
    }
}

/**
 * The gear as a picture ([GearArt]): number, bars and what the trainer is doing. The Karoo takes a
 * picture a second at most, so one is only sent when something changed: then the first press
 * after a pause shows at once, and quick presses show within the second.
 */
class GearField(extension: String) : DataTypeImpl(extension, "gearbar") {
    override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
        val main = Handler(Looper.getMainLooper())
        val w = config.viewSize.first.takeIf { it > 0 } ?: 240
        val h = config.viewSize.second.takeIf { it > 0 } ?: 125
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        var shown: Pair<GearFace, Boolean>? = null
        var sentAt = 0L
        emitter.onNext(UpdateGraphicConfig(showHeader = false))
        Timber.i("%s: gear field shown, %d x %d%s", TAG, w, h, if (config.preview) " (preview)" else "")
        val tick = object : Runnable {
            override fun run() {
                val now = SystemClock.elapsedRealtime()
                val face = (if (config.preview) GearFace.SAMPLE else GearFace.now()) to GearArt.night(context)
                // Sent again every 10 s even unchanged, in case a picture was not taken.
                if (now - sentAt >= PICTURE_MS && (face != shown || now - sentAt > 10_000)) {
                    try {
                        GearArt.draw(Canvas(bitmap), w, h, face.first, face.second)
                        emitter.updateView(RemoteViews(context.packageName, R.layout.field).apply { setImageViewBitmap(R.id.field_image, bitmap) })
                        shown = face
                    } catch (e: Exception) {
                        Timber.w(e, "%s: gear field could not be drawn", TAG)
                    }
                    sentAt = now
                }
                main.postDelayed(this, 100)
            }
        }
        main.post(tick)
        emitter.setCancellable { main.removeCallbacks(tick) }
    }

    private companion object {
        /** karoo-ext drops pictures sent less than 900 ms after the last one. */
        const val PICTURE_MS = 950L
    }
}

object Fields {
    fun all(extension: String): List<DataTypeImpl> = listOf(
        GearField(extension),
        NumberField(extension, "gear") { Live.gear.toDouble().takeIf { it > 0 } },
        NumberField(extension, "target", empty = "Free") { Live.targetW?.toDouble() },
        // The Karoo keeps times in milliseconds.
        NumberField(extension, "stepleft", DataType.Type.ELAPSED_TIME, "No plan") { Live.stepLeft?.let { it * 1000 } },
        NumberField(extension, "workleft", DataType.Type.ELAPSED_TIME, "No plan") { Live.workoutLeft?.let { it * 1000 } },
        NumberField(extension, "vspeed") { Live.virtualKmh },
    )
}
