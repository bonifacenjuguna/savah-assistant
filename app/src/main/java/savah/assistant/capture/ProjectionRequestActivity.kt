package savah.assistant.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import savah.assistant.core.Core
import savah.assistant.core.Engine
import savah.assistant.core.Severity

/** Transparent activity that asks the user for screen-capture consent. */
class ProjectionRequestActivity : ComponentActivity() {

    private val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val i = Intent(this, CaptureService::class.java).apply {
                action = CaptureService.ACTION_INIT
                putExtra(CaptureService.EXTRA_CODE, res.resultCode)
                putExtra(CaptureService.EXTRA_DATA, res.data)
                putExtra(CaptureService.EXTRA_THEN, intent.getStringExtra(CaptureService.EXTRA_THEN))
            }
            startForegroundService(i)
        } else {
            Core.log(Engine.CAPTURE, "Screen capture permission was declined", Severity.WARNING)
            stopService(Intent(this, CaptureService::class.java))
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        launcher.launch(mpm.createScreenCaptureIntent())
    }
}
