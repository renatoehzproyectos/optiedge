package com.optiedge

import android.content.Context
import java.io.File

object ErrorLog {
    private var file: File? = null

    fun init(c: Context) {
        if (file != null) return
        file = File(c.filesDir, "errores.txt")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            add("CIERRE: " + e.stackTraceToString().take(8000))
            previous?.uncaughtException(t, e)
        }
    }

    @Synchronized fun add(msg: String) {
        val f = file ?: return
        try {
            val time = java.text.SimpleDateFormat("dd/MM HH:mm:ss", java.util.Locale.US).format(java.util.Date())
            f.writeText((f.takeIf { it.exists() }?.readText().orEmpty() + "[$time] $msg\n\n").takeLast(60000))
        } catch (e: Exception) { }
    }

    fun read() = file?.takeIf { it.exists() }?.readText().orEmpty()
    fun clear() { file?.delete() }
}
