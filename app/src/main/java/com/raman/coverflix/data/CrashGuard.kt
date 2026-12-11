package com.raman.coverflix.data

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import java.lang.ref.WeakReference

/**
 * Keeps one bad response, plugin or frame from closing the whole app.
 *
 *  - [handler] goes on every long-lived CoroutineScope: a failed background job is logged instead of killing the process.
 *  - Exceptions on background threads (CloudStream plugins, torrent / network threads, executors) are logged; the
 *    thread dies, the app doesn't.
 *  - An exception escaping the main looper is caught there and the screen is rebuilt (the player session survives that).
 *    Three of those in 20 s means something is really broken: then the normal crash happens.
 *
 * The last error is kept in the "crash_guard" prefs ([lastError]) so a real bug can still be traced.
 */
object CrashGuard {
    private const val TAG = "Reikai"
    private const val WINDOW_MS = 20_000L
    private const val MAX_IN_WINDOW = 3

    @Volatile private var installed = false
    @Volatile private var dying = false
    private var appCtx: Context? = null
    private val recent = ArrayDeque<Long>()

    /** Foreground activity, rebuilt after a recovered main-thread error. */
    @Volatile var activity: WeakReference<Activity>? = null

    val handler = CoroutineExceptionHandler { _, e -> if (e !is CancellationException) record(e, "coroutine") }

    val lastError: String? get() = appCtx?.getSharedPreferences("crash_guard", Context.MODE_PRIVATE)?.getString("last", null)

    fun install(context: Context) {
        if (installed) return
        installed = true
        appCtx = context.applicationContext
        val original = Thread.getDefaultUncaughtExceptionHandler()
        val main = Looper.getMainLooper().thread

        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            when {
                dying || isFatal(e) -> { save(e); original?.uncaughtException(t, e) }
                // Main thread, but the looper is still running: a coroutine on Dispatchers.Main reported its failure.
                // When that coroutine was a composable's effect, Compose's recomposer has died with it and the screen
                // is frozen for good (no more frames, no input), which on TV looked like a hang. Rebuild the screen.
                t === main -> {
                    record(e, "main coroutine")
                    if (tooMany()) { dying = true; original?.uncaughtException(t, e) }
                    else Handler(Looper.getMainLooper()).post { recover() }
                }
                else -> record(e, "thread ${t.name}")
            }
        }

        // Exceptions thrown while the main looper dispatches a message end up here instead of ending the process.
        Handler(Looper.getMainLooper()).postAtFrontOfQueue {
            while (true) {
                try {
                    Looper.loop()
                    return@postAtFrontOfQueue // the looper was quit: the process is going away anyway
                } catch (e: Throwable) {
                    if (isFatal(e) || duringLifecycle(e) || tooMany()) {
                        dying = true
                        save(e)
                        throw e
                    }
                    record(e, "main")
                    recover()
                }
            }
        }
    }

    private fun record(e: Throwable, where: String) {
        Log.e(TAG, "Recovered from an error ($where)", e)
        save(e)
    }

    private fun save(e: Throwable) {
        runCatching {
            appCtx?.getSharedPreferences("crash_guard", Context.MODE_PRIVATE)?.edit()
                ?.putString("last", Log.getStackTraceString(e).take(6_000))
                ?.putLong("at", System.currentTimeMillis())?.apply()
        }
    }

    @Synchronized
    private fun tooMany(): Boolean {
        val now = SystemClock.elapsedRealtime()
        while (recent.isNotEmpty() && now - recent.first() > WINDOW_MS) recent.removeFirst()
        recent.addLast(now)
        return recent.size > MAX_IN_WINDOW
    }

    private fun recover() {
        val a = activity?.get() ?: return
        if (a.isFinishing || a.isDestroyed) return
        runCatching { Toast.makeText(a, "Something went wrong — reloaded the screen", Toast.LENGTH_SHORT).show() }
        // A half-finished frame can leave the view tree stuck; a fresh one is the safe way back.
        runCatching { a.recreate() }
    }

    private fun isFatal(e: Throwable): Boolean = e is OutOfMemoryError || e is InternalError

    /** Failures while an activity is being created / resumed leave the framework in an unknown state: don't paper over them. */
    private fun duringLifecycle(e: Throwable): Boolean = generateSequence(e) { it.cause }.take(6).any { t ->
        t.stackTrace.take(40).any {
            it.className == "android.app.ActivityThread" && (it.methodName.startsWith("handleLaunchActivity") ||
                it.methodName.startsWith("performLaunchActivity") || it.methodName.startsWith("handleBindApplication") ||
                it.methodName.startsWith("handleRelaunchActivity"))
        }
    }
}
