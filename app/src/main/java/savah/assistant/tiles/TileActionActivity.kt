package savah.assistant.tiles

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import savah.assistant.security.AppLock
import savah.assistant.security.AuthLevel
import savah.assistant.capture.CaptureService
import savah.assistant.core.Core
import savah.assistant.overlay.OverlayService
import savah.assistant.ui.MainActivity

/**
 * Invisible stop-over for Quick Settings tiles. Launching it from a tile closes the notification shade, and an
 * activity that is on screen may start foreground services, which a tile on its own may not. It does its one job
 * and finishes at once, without any animation.
 */
class TileActionActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Core.init(this)
        val what = intent?.getStringExtra(EXTRA_DO)
        // With the Savah lock and its guard on, a capture or the overlay starts only after the fingerprint / face / screen-lock check.
        // Opening the app needs no check here: the app shows its own lock screen.
        if (what != DO_OPEN && AppLock.needsAuth(AuthLevel.ENTRY)) {
            AppLock.authenticate(this, "Confirm it is you", "Quick Settings tile") { ok ->
                if (ok) perform(what, AUTH_EXTRA_MS)
                done()
            }
            return
        }
        perform(what, 0L)
        done()
    }

    private fun perform(what: String?, extraDelay: Long) {
        when (what) {
            DO_SHOT -> CaptureService.send(this, CaptureService.ACTION_SHOT, SHADE_MS + extraDelay)
            DO_RECORD -> CaptureService.send(this, CaptureService.ACTION_REC_START, SHADE_MS + extraDelay)
            DO_OVERLAY_ON -> OverlayService.turnOn(this)
            DO_TALK -> {
                savah.assistant.ui.VoiceSession.askToTalk()
                startActivity(Intent(this, MainActivity::class.java).putExtra("screen", "voice_control")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))   // so an open app hears about it
            }
            DO_OPEN -> startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun done() {
        finish()
        @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_DO = "do"
        const val DO_SHOT = "shot"
        const val DO_RECORD = "record"
        const val DO_OVERLAY_ON = "overlay_on"
        const val DO_OPEN = "open"
        const val DO_TALK = "talk"
        /** Time the shade needs to slide away, so it is not in the picture. */
        private const val SHADE_MS = 450L
        /** After a check, the system prompt needs a moment to leave the screen before a screenshot is taken. */
        private const val AUTH_EXTRA_MS = 400L

        fun intent(ctx: Context, what: String) = Intent(ctx, TileActionActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_NO_HISTORY or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
            .putExtra(EXTRA_DO, what)
    }
}
