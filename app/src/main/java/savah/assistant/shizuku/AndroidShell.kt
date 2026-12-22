package savah.assistant.shizuku

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import savah.assistant.BuildConfig
import savah.assistant.accessibility.SavahAccessibilityService
import savah.assistant.core.AppLog

/** The real thing: a small Shizuku user service that stays connected while Savah runs. */
class AndroidShell(private val context: Context) : Shell {
    override fun state(): ShizukuState = stateOf(context)

    override suspend fun run(argv: List<String>): ShellResult? {
        val service = connect() ?: return null
        val raw = withContext(Dispatchers.IO) { runCatching { service.run(argv.toTypedArray()) }.getOrNull() }
            ?: return ShellResult(-1, "The connection to Shizuku was lost while the command ran.")
        return ShellResult(raw.substringBefore('\n').toIntOrNull() ?: -1, raw.substringAfter('\n', ""))
    }

    override fun accessibilityKey(key: String): Boolean? {
        val service = SavahAccessibilityService.instance ?: return null
        val action = when (key) {
            "home" -> AccessibilityService.GLOBAL_ACTION_HOME
            "back" -> AccessibilityService.GLOBAL_ACTION_BACK
            "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            else -> return false
        }
        return service.performGlobalAction(action)
    }

    override fun show(text: String) = AppLog.i("Shizuku", text)

    private suspend fun connect(): IShellService? = lock.withLock {
        cached?.takeIf { it.asBinder().pingBinder() }?.let { return@withLock it }
        val waiting = CompletableDeferred<IShellService>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder == null || !binder.pingBinder()) return
                val s = IShellService.Stub.asInterface(binder)
                cached = s
                waiting.complete(s)
            }
            override fun onServiceDisconnected(name: ComponentName?) { cached = null }
        }
        val args = Shizuku.UserServiceArgs(ComponentName(context.packageName, ShellService::class.java.name))
            .daemon(false).processNameSuffix("shell").tag("savah-shell")
            .debuggable(BuildConfig.DEBUG).version(BuildConfig.VERSION_CODE)
        if (runCatching { Shizuku.bindUserService(args, connection) }.isFailure) return null
        withTimeoutOrNull(6_000) { waiting.await() }
    }

    companion object {
        private const val SHIZUKU_APP = "moe.shizuku.privileged.api"
        private val lock = Mutex()
        @Volatile private var cached: IShellService? = null

        fun stateOf(context: Context): ShizukuState = runCatching {
            when {
                !Shizuku.pingBinder() ->
                    if (runCatching { context.packageManager.getPackageInfo(SHIZUKU_APP, 0) }.isSuccess) ShizukuState.NOT_RUNNING
                    else ShizukuState.NOT_INSTALLED
                Shizuku.isPreV11() -> ShizukuState.TOO_OLD
                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> ShizukuState.NO_PERMISSION
                else -> ShizukuState.READY
            }
        }.getOrDefault(ShizukuState.NOT_RUNNING)

        /** Shows Shizuku's own allow / deny box. */
        fun askPermission() { runCatching { Shizuku.requestPermission(1) } }
    }
}
