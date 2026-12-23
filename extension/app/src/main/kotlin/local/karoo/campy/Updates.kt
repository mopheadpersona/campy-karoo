package local.karoo.campy

import android.content.Context
import android.os.Handler
import android.os.SystemClock
import androidx.core.content.pm.PackageInfoCompat
import io.hammerhead.karooext.KarooSystemService
import io.hammerhead.karooext.models.HttpResponseState
import io.hammerhead.karooext.models.KarooAppManifest
import io.hammerhead.karooext.models.OnHttpResponse
import io.hammerhead.karooext.models.SystemNotification
import kotlinx.serialization.json.Json

/** A version of this add-on; [news]: the beginning of what is new in it. */
data class Version(val code: Int, val name: String, val news: String = "") {
    companion object {
        /** The one installed, as Android knows it: BuildConfig's constants were once left over from the build before. */
        fun installed(c: Context): Version = c.packageManager.getPackageInfo(c.packageName, 0).let { Version(PackageInfoCompat.getLongVersionCode(it).toInt(), it.versionName ?: "") }
    }
}

/**
 * Tells the rider about a new version. The Karoo can install it with one tap (Extensions, Campy
 * Karoo, Update), but it only looks for one when that page is opened, and says nothing by itself
 * (Karoo 3, 23.12.2026). So once a day, outside of rides, this reads the same small file on GitHub
 * as the Karoo does then. Nothing about the rider or the Karoo is sent along.
 */
class Updates(private val karoo: KarooSystemService, private val handler: Handler, private val prefs: Prefs, private val mine: Version) {
    private var asking: String? = null
    private var triedAt = SystemClock.elapsedRealtime() - AGAIN_MS + FIRST_MS
    private val giveUp = Runnable { if (done()) Live.say("New version? No answer from GitHub") }

    /** Called every few seconds. */
    fun check(riding: Boolean) {
        val up = SystemClock.elapsedRealtime()
        if (riding || !prefs.updates || asking != null || !karoo.connected || up - triedAt < AGAIN_MS || !due(prefs.updatesAskedAt, System.currentTimeMillis())) return
        triedAt = up
        // Without a network it fails at once, and is tried again in a while.
        asking = karoo.addConsumer<OnHttpResponse>(OnHttpResponse.MakeHttpRequest("GET", URL, waitForConnection = false), onError = { handler.post { done() } }) { e ->
            handler.post { (e.state as? HttpResponseState.Complete)?.let { if (done()) answered(it) } }
        }
        handler.postDelayed(giveUp, WAIT_MS)
    }

    /** Whether it was still being asked. */
    private fun done(): Boolean {
        handler.removeCallbacks(giveUp)
        karoo.removeConsumer(asking ?: return false)
        asking = null
        return true
    }

    private fun answered(r: HttpResponseState.Complete) {
        val text = r.body?.takeIf { r.statusCode == 200 }?.decodeToString() ?: return Live.say("New version? GitHub said ${r.error ?: r.statusCode}")
        prefs.updatesAskedAt = System.currentTimeMillis()
        val new = newer(text, mine.code)
        Live.newVersion = new
        if (new == null || new.code <= prefs.updatesTold) return
        // Once for each version. It stays in the Control Center until it is tapped or wiped away.
        if (karoo.dispatch(SystemNotification("campy-update", "Version ${new.name} is out", listOf(new.news, "Tap here, then Campy Karoo, Update.").filter { it.isNotEmpty() }.joinToString("\n"), "Campy Karoo", SystemNotification.Style.UPDATE, "Extensions", EXTENSIONS))) {
            prefs.updatesTold = new.code
            Live.say("Version ${new.name} is out: told in the Control Center")
        }
    }

    companion object {
        /** Where the Karoo's own Update button gets it from, too. */
        const val URL = "https://github.com/mopheadpersona/campy-karoo/releases/latest/download/manifest.json"
        /** Opens the Karoo's list of extensions. */
        const val EXTENSIONS = "io.hammerhead.action.APP_LIST"
        private const val EVERY_MS = 24 * 3_600_000L
        private const val AGAIN_MS = 600_000L
        private const val FIRST_MS = 60_000L
        private const val WAIT_MS = 60_000L

        private val json = Json { ignoreUnknownKeys = true }

        /** The version in the manifest, if it is newer than [mine]; null if it isn't, or can't be read. */
        fun newer(manifest: String, mine: Int): Version? = try {
            json.decodeFromString(KarooAppManifest.serializer(), manifest).let { m -> Version(m.latestVersionCode, m.latestVersion, short(m.releaseNotes ?: "")).takeIf { it.code > mine && m.packageName == "local.karoo.campy" } }
        } catch (e: IllegalArgumentException) { null }

        /** The first sentences that fit into [room] letters, or as much of the first one. */
        fun short(notes: String, room: Int = 110): String {
            val said = notes.trim().split(Regex("(?<=[.!?])\\s+")).runningReduce { a, b -> "$a $b" }.lastOrNull { it.length <= room }
            return said ?: (notes.trim().take(room - 1).substringBeforeLast(' ').trimEnd(',', ';', ':', ' ') + "…")
        }

        /** Is it time to ask again? By the clock, which may have been set back: then it is. */
        fun due(lastMs: Long, nowMs: Long) = nowMs - lastMs !in 0 until EVERY_MS
    }
}
