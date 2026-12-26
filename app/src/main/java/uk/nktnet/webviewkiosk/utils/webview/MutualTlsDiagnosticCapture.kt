package uk.nktnet.webviewkiosk.utils.webview

import android.content.Context
import android.os.Process
import android.util.Log
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class MutualTlsCapturePhase(val fileName: String) {
    ForceStop("mtls-force-stop.txt"),
    Reboot("mtls-reboot.txt"),
}

internal object MutualTlsDiagnosticCapture {
    private const val PREFERENCES_NAME = "mutual_tls_diagnostics"
    private const val KEY_ACTIVE = "active"
    private const val KEY_PHASE = "phase"
    private const val FILE_NAME = "mtls-diagnostics.txt"
    private const val MAX_FILE_SIZE_BYTES = 512 * 1024L
    private const val TAG = "MutualTlsDiagnosticCapture"

    private val lock = Any()

    fun start(context: Context, phase: MutualTlsCapturePhase) {
        synchronized(lock) {
            val appContext = context.applicationContext
            val preferences =
                appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            if (!preferences.edit().putBoolean(KEY_ACTIVE, false).commit()) {
                throw IOException("Unable to stop the previous diagnostic capture.")
            }
            val file = file(appContext)
            file.writeText(
                "Capture started: ${phase.fileName}\n",
                Charsets.UTF_8,
            )
            val saved =
                preferences.edit()
                    .putString(KEY_PHASE, phase.name)
                    .putBoolean(KEY_ACTIVE, true)
                    .commit()
            if (!saved) {
                throw IOException("Unable to save diagnostic capture state.")
            }
        }
    }

    fun log(context: Context, priority: Int, tag: String, message: String) {
        when (priority) {
            Log.ERROR -> Log.e(tag, message)
            Log.WARN -> Log.w(tag, message)
            Log.DEBUG -> Log.d(tag, message)
            Log.VERBOSE -> Log.v(tag, message)
            else -> Log.i(tag, message)
        }

        synchronized(lock) {
            val appContext = context.applicationContext
            val preferences =
                appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            if (!preferences.getBoolean(KEY_ACTIVE, false)) {
                return
            }

            val line =
                "${SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date())} " +
                    "${Process.myPid()} ${Process.myTid()} " +
                    "${priorityCharacter(priority)} $tag: $message\n"
            try {
                val file = file(appContext)
                val bytes = line.toByteArray(Charsets.UTF_8)
                if (file.length() + bytes.size > MAX_FILE_SIZE_BYTES) {
                    preferences.edit().putBoolean(KEY_ACTIVE, false).commit()
                    Log.e(TAG, "Diagnostic capture stopped after reaching its size limit.")
                    return
                }
                file.appendBytes(bytes)
            } catch (error: IOException) {
                preferences.edit().putBoolean(KEY_ACTIVE, false).commit()
                Log.e(TAG, "Unable to persist diagnostic log.", error)
            }
        }
    }

    fun finish(context: Context) {
        synchronized(lock) {
            val saved =
                context.applicationContext
                    .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ACTIVE, false)
                .commit()
            if (!saved) {
                throw IOException("Unable to finish the diagnostic capture.")
            }
        }
    }

    fun file(context: Context): File =
        File(context.applicationContext.filesDir, FILE_NAME)

    fun exportFileName(context: Context): String {
        val preferences =
            context.applicationContext.getSharedPreferences(
                PREFERENCES_NAME,
                Context.MODE_PRIVATE,
            )
        return MutualTlsCapturePhase.values()
            .firstOrNull { it.name == preferences.getString(KEY_PHASE, null) }
            ?.fileName
            ?: MutualTlsCapturePhase.ForceStop.fileName
    }

    private fun priorityCharacter(priority: Int) =
        when (priority) {
            Log.ERROR -> 'E'
            Log.WARN -> 'W'
            Log.DEBUG -> 'D'
            Log.VERBOSE -> 'V'
            else -> 'I'
        }
}
