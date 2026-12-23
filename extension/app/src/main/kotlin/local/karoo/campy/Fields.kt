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
 * A field that is a picture. The Karoo takes a picture a second at most, so one is only sent when
 * something changed: then the first press after a pause shows at once, and quick presses show
 * within the second. [face]: what to show, or a sample for the Karoo's field picker. [shown]: the
 * field came onto the page, or left it.
 */
class PictureField<F>(
    extension: String,
    typeId: String,
    private val face: (sample: Boolean) -> F,
    private val draw: (Canvas, Int, Int, F, Boolean) -> Unit,
    private val shown: (Boolean) -> Unit = {},
) : DataTypeImpl(extension, typeId) {
    override fun startView(context: Context, config: ViewConfig, emitter: ViewEmitter) {
        val main = Handler(Looper.getMainLooper())
        val w = config.viewSize.first.takeIf { it > 0 } ?: 240
        val h = config.viewSize.second.takeIf { it > 0 } ?: 125
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        var last: Pair<F, Boolean>? = null
        var sentAt = 0L
        var fresh = false
        emitter.onNext(UpdateGraphicConfig(showHeader = false))
        Timber.i("%s: field %s shown, %d x %d%s", TAG, typeId, w, h, if (config.preview) " (preview)" else "")
        if (!config.preview) shown(true)
        val tick = object : Runnable {
            override fun run() {
                val now = SystemClock.elapsedRealtime()
                val next = face(config.preview) to GearArt.night(context)
                // The Karoo doesn't take every picture, above all not while it is still opening the page: so one
                // is sent again when a page has come up, soon after it was new, and every 10 s.
                val news = next != last || Live.pageShownAt > sentAt
                if (now - sentAt >= PICTURE_MS && (news || now - sentAt > if (fresh) 2_000 else 10_000)) {
                    try {
                        draw(Canvas(bitmap), w, h, next.first, next.second)
                        emitter.updateView(RemoteViews(context.packageName, R.layout.field).apply { setImageViewBitmap(R.id.field_image, bitmap) })
                        last = next
                    } catch (e: Exception) {
                        Timber.w(e, "%s: field %s could not be drawn", TAG, typeId)
                    }
                    sentAt = now
                    fresh = news
                }
                main.postDelayed(this, 100)
            }
        }
        main.post(tick)
        emitter.setCancellable {
            main.removeCallbacks(tick)
            if (!config.preview) shown(false)
        }
    }

    private companion object {
        /** karoo-ext drops pictures sent less than 900 ms after the last one. */
        const val PICTURE_MS = 950L
    }
}

object Fields {
    fun all(extension: String): List<DataTypeImpl> = listOf(
        PictureField(extension, "realgear", { sample -> if (sample) BikeFace.SAMPLE else BikeFace.now() }, BikeArt::field) { on -> if (on) Live.gearFields.incrementAndGet() else Live.gearFields.decrementAndGet() },
        PictureField(extension, "gearbar", { sample -> if (sample) GearFace.SAMPLE else GearFace.now() }, GearArt::draw),
        NumberField(extension, "gear") { Live.gear.toDouble().takeIf { it > 0 } },
        NumberField(extension, "target", empty = "Free") { Live.targetW?.toDouble() },
        // The Karoo keeps times in milliseconds.
        NumberField(extension, "stepleft", DataType.Type.ELAPSED_TIME, "No plan") { Live.stepLeft?.let { it * 1000 } },
        NumberField(extension, "workleft", DataType.Type.ELAPSED_TIME, "No plan") { Live.workoutLeft?.let { it * 1000 } },
        NumberField(extension, "vspeed") { Live.virtualKmh },
    )
}
