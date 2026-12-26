package com.happen.app.data

import android.content.Context
import android.content.Intent
import android.database.SQLException
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.time.Instant

/**
 * A small error log that stays on this phone until the user shares it.
 * Never pass it a key, food name, description, barcode, weight, photo, file name or reply body.
 * Exception messages are left out because they can quote any of these.
 */
object ErrorLog {
    private const val MAX_BYTES = 64 * 1024
    /** A safety net only. Callers must not pass keys in the first place. */
    private val KEYS = Regex("\\bsk-\\S+|\\bAIza\\S+|\\bAQ\\.\\S+|Bearer \\S+")
    private var file: File? = null
    private var version = "?"

    @Synchronized
    fun start(context: Context) {
        version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
        file = File(context.noBackupFilesDir, "errors.txt") // never copied to a cloud or a new phone
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            add("crash thread=${thread.name}", e)
            previous?.uncaughtException(thread, e)
        }
    }

    /** Never throws. Does nothing before [start], so unit tests can run code that logs. */
    @Synchronized
    fun add(event: String, error: Throwable? = null) {
        val file = file ?: return
        runCatching {
            file.appendText("${Instant.now()} v$version ${clean(event)}\n${error?.let(::trace).orEmpty()}")
            if (file.length() > MAX_BYTES) file.writeText(file.readText().takeLast(MAX_BYTES / 2).substringAfter('\n'))
        }
    }

    /** Null if nothing has been recorded. */
    @Synchronized
    fun shareIntent(context: Context): Intent? {
        val text = file?.takeIf { it.exists() }?.readText() ?: return null
        val copy = File(File(context.cacheDir, "log").apply { mkdirs() }, "happen-errors.txt")
        copy.writeText("Happen $version, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}\n\n$text")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", copy)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, null)
    }

    internal fun clean(text: String) = text.replace(Regex("\\p{Cntrl}+"), " ").replace(KEYS, "[key]").take(300)

    /** Types and code positions. SQLite messages name tables and constraints, never values, so they stay. */
    internal fun trace(error: Throwable): String = generateSequence(error) { it.cause }.take(5).joinToString("") { e ->
        val message = if (e is SQLException) ": ${clean(e.message.orEmpty())}" else ""
        val frames = e.stackTrace.filterIndexed { i, f -> i < 12 || f.className.startsWith("com.happen.app") }.take(40)
        "  ${e.javaClass.name}$message\n" + frames.joinToString("") { "    at $it\n" }
    }
}
