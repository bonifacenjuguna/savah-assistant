package savah.assistant.tiles

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import savah.assistant.R
import savah.assistant.capture.CaptureService
import savah.assistant.core.*
import savah.assistant.overlay.OverlayService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Shared behaviour of the Savah Quick Settings tiles. A tile only listens while the panel is open, and it
 * follows the real state (recording, overlay running) so it never shows something stale.
 */
abstract class SavahTile : TileService() {
    private var job: Job? = null

    override fun onCreate() { super.onCreate(); Core.init(this) }

    /** Android calls these when the person adds or removes the tile; the app's picker shows it as Added. */
    protected open val tileName: String get() = javaClass.simpleName
    override fun onTileAdded() { Core.store.setTileAdded(tileName, true) }
    override fun onTileRemoved() { Core.store.setTileAdded(tileName, false) }

    override fun onStartListening() {
        Core.store.setTileAdded(tileName, true)       // listening means it is in the panel
        render()
        job?.cancel()
        job = CoroutineScope(SupervisorJob() + Dispatchers.Main).launch { changes().collect { render() } }
    }

    override fun onStopListening() { job?.cancel(); job = null }

    override fun onDestroy() {
        job?.cancel(); job = null
        super.onDestroy()
        LeakWatch.watch(this, "service")   // debug builds only (Step 1.6)
    }

    /** Emits whenever something this tile shows has changed. */
    protected abstract fun changes(): Flow<*>
    protected abstract fun render()

    protected fun paint(state: Int, label: String, subtitle: String?, icon: Int) {
        val t = qsTile ?: return
        t.state = state
        t.label = label
        if (Build.VERSION.SDK_INT >= 29) t.subtitle = subtitle
        t.icon = Icon.createWithResource(this, icon)
        t.updateTile()
    }

    /** Closes the shade, then lets the stop-over activity do [what] with the screen free. */
    protected fun collapseAnd(what: String) {
        // on a locked phone, with the Savah lock and its guard on, the tile first asks for the phone to be unlocked
        if (isLocked && Core.store.appLockEnabled && Core.store.guardEntryPoints) unlockAndRun { launchCollapse(what) } else launchCollapse(what)
    }

    // The Intent version of startActivityAndCollapse is only called below Android 14 (the else branch). Android 14+ uses the PendingIntent version.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchCollapse(what: String) {
        val i = TileActionActivity.intent(this, what)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, what.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION") startActivityAndCollapse(i)
        }
    }

    protected fun say(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    protected fun captureOn() = Core.store.engineEnabled(Engine.CAPTURE)
}

/** One tap: the shade closes and a screenshot is taken (also while recording). */
class ScreenshotTile : SavahTile() {
    override fun changes() = combine(Core.recording, Core.projectionReady) { a, b -> a to b }

    override fun render() {
        when {
            !captureOn() -> paint(Tile.STATE_INACTIVE, "Screenshot", "Engine off", R.drawable.ic_camera)
            else -> paint(Tile.STATE_INACTIVE, "Screenshot", "Tap to capture", R.drawable.ic_camera)
        }
    }

    override fun onClick() {
        if (!captureOn()) { say("Switch on the Capture Engine in Savah first"); collapseAnd(TileActionActivity.DO_OPEN); return }
        collapseAnd(TileActionActivity.DO_SHOT)
    }
}

/** Starts a recording (the shade closes first); lights up while recording and a second tap stops it. */
class RecordTile : SavahTile() {
    override fun changes() = combine(Core.recording, Core.recordingPaused, Core.recordingSeconds) { a, b, c -> Triple(a, b, c) }

    override fun render() {
        val secs = Core.recordingSeconds.value
        when {
            Core.recording.value && Core.recordingPaused.value -> paint(Tile.STATE_ACTIVE, "Recording", "Paused", R.drawable.ic_stop)
            Core.recording.value -> paint(Tile.STATE_ACTIVE, "Recording", "%02d:%02d, tap to stop".format(secs / 60, secs % 60), R.drawable.ic_stop)
            !captureOn() -> paint(Tile.STATE_INACTIVE, "Record", "Engine off", R.drawable.ic_video)
            else -> paint(Tile.STATE_INACTIVE, "Record", "Tap to start", R.drawable.ic_video)
        }
    }

    override fun onClick() {
        when {
            Core.recording.value -> CaptureService.sendToRunning(this, CaptureService.ACTION_REC_STOP)
            !captureOn() -> { say("Switch on the Capture Engine in Savah first"); collapseAnd(TileActionActivity.DO_OPEN) }
            else -> collapseAnd(TileActionActivity.DO_RECORD)
        }
    }
}

/** The overlay on or off. Off leaves the one-button card in the shade, exactly like the card's own Turn off. */
class OverlayTile : SavahTile() {
    override fun changes() = combine(Core.overlayRunning, Core.overlayLocked) { a, b -> a to b }

    override fun render() {
        when {
            Core.overlayRunning.value && Core.overlayLocked.value -> paint(Tile.STATE_ACTIVE, "Overlay", "On, locked", R.drawable.ic_float)
            Core.overlayRunning.value -> paint(Tile.STATE_ACTIVE, "Overlay", "On", R.drawable.ic_float)
            else -> paint(Tile.STATE_INACTIVE, "Overlay", "Off", R.drawable.ic_float)
        }
    }

    override fun onClick() {
        if (Core.overlayRunning.value) OverlayService.turnOff(this)
        else collapseAnd(TileActionActivity.DO_OVERLAY_ON)
    }
}

/** One tap: the shade closes, the Voice Control Center opens and starts listening. */
class TalkTile : SavahTile() {
    override fun changes() = kotlinx.coroutines.flow.flowOf(Unit)
    override fun render() = paint(Tile.STATE_INACTIVE, "Talk", "To Savah", R.drawable.ic_mic)
    override fun onClick() = collapseAnd(TileActionActivity.DO_TALK)
}
