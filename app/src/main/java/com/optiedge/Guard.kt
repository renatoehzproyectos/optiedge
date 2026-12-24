package com.optiedge

import android.app.*
import android.content.*
import android.content.pm.ApplicationInfo
import android.os.IBinder
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

fun shell(cmd: String): Pair<Boolean, String> = try {
    val m = Shizuku::class.java.getDeclaredMethod("newProcess",
        Array<String>::class.java, Array<String>::class.java, String::class.java)
    m.isAccessible = true
    val p = m.invoke(null, arrayOf("sh", "-c", "($cmd) 2>&1"), null, null) as Process
    var out = ""
    val reader = thread { out = try { p.inputStream.bufferedReader().readText().trim() } catch (e: Exception) { "" } }
    reader.join(90_000)
    val code = if (reader.isAlive) { p.destroy(); out = "Sin respuesta en 90 s"; -1 } else p.waitFor()
    if (code != 0) ErrorLog.add("$cmd -> código $code\n${out.take(1000)}")
    (code == 0) to out
} catch (e: Exception) {
    ErrorLog.add("$cmd\n${e.stackTraceToString().take(2000)}")
    false to e.toString()
}

fun Context.guardPrefs(): SharedPreferences = getSharedPreferences("guard", Context.MODE_PRIVATE)

// Mensajería, correo, relojes y similares quedan exentos por defecto
fun Context.exceptions(): Set<String> = guardPrefs().getStringSet("skip", null) ?: setOf(
    "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "org.thoughtcrime.securesms",
    "com.facebook.orca", "com.discord", "moe.shizuku.privileged.api")

class Guard : Service() {
    @Volatile private var active = false
    private var worker: Thread? = null

    private var lastCompact = 0L
    private var listening = false

    // Al apagar la pantalla se compacta, como mucho una vez cada 10 minutos
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (lastCompact != 0L && now - lastCompact < 600_000) return
            lastCompact = now
            thread {
                if (!Shizuku.pingBinder()) return@thread
                // Restringe las apps cerradas sin esperar al siguiente minuto
                try { if (active) cycle() } catch (e: Exception) { ErrorLog.add("Guardián: ${e.message}") }
                compactApps()
            }
        }
    }

    private fun compactApps() {
        val start = android.os.SystemClock.elapsedRealtime()
        var accepted = 0
        val ps = shell("dumpsys activity processes | grep ProcessRecord")
        Regex("""ProcessRecord\{\w+ \d+:([^/\s}]+)/""").findAll(ps.second)
            .map { it.groupValues[1] }.filter { it != "system" }.distinct()
            .toList().chunked(8).forEach { group ->
                if (active) accepted += shell(group.joinToString(" ") { "am compact full $it >/dev/null 2>&1 && echo OK &" } + " wait")
                    .second.lines().count { it == "OK" }
            }
        if (active) shell("am compact system")
        guardPrefs().edit().putLong("lastRun", System.currentTimeMillis()).putInt("lastCount", accepted)
            .putLong("lastMs", android.os.SystemClock.elapsedRealtime() - start)
            .putInt("runs", guardPrefs().getInt("runs", 0) + 1).apply()
    }

    // Poca RAM (menos del 35 % libre): compacta, como mucho cada 10 minutos
    private fun compactIfLow() {
        val m = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(m)
        val now = android.os.SystemClock.elapsedRealtime()
        if (!Shizuku.pingBinder() || m.availMem * 100 / m.totalMem >= 35) return
        if (lastCompact != 0L && now - lastCompact < 600_000) return
        lastCompact = now
        compactApps()
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        ErrorLog.init(this)
        startForeground(1, note("Vigilando apps cerradas"))
        if (!listening) {
            registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
            listening = true
        }
        if (!active) {
            active = true
            // Compactación periódica; se relee el intervalo cada segundo
            thread {
                var waited = 0
                while (active) {
                    try { Thread.sleep(1000) } catch (e: InterruptedException) { }
                    val every = guardPrefs().getInt("every", 0)
                    if (every > 0 && ++waited >= every && active && Shizuku.pingBinder()) {
                        try { compactApps() } catch (e: Exception) { ErrorLog.add("Compactación: ${e.message}") }
                        waited = 0
                    }
                }
            }
            worker = thread {
                while (active) {
                    try { cycle(); if (guardPrefs().getInt("every", 0) == 0) compactIfLow() } catch (e: Exception) { ErrorLog.add("Guardián: ${e.stackTraceToString().take(2000)}"); notify("Error: ${e.message}") }
                    try { Thread.sleep(60_000) } catch (e: InterruptedException) { }
                }
                if (!guardPrefs().getBoolean("on", false)) restore()
            }
        }
        return START_STICKY
    }

    private fun note(t: String): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("guard", "Guardián", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, "guard").setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("OptiEdge Guardián").setContentText(t).setOngoing(true).build()
    }

    private fun notify(t: String) = getSystemService(NotificationManager::class.java).notify(1, note(t))

    @Synchronized private fun cycle() {
        if (!Shizuku.pingBinder()) return notify("Esperando a Shizuku")
        val recents = shell("dumpsys activity recents")
        val front = shell("dumpsys activity activities | grep ResumedActivity")
        val services = shell("dumpsys activity services | grep -E 'ServiceRecord|isForeground=true|packageName='")
        val ps = shell("ps -A -o NAME")
        // Si no se puede saber qué está en uso, no se toca nada
        if (!recents.first || !recents.second.contains("RECENT TASKS") || !front.first || !services.first || !ps.first)
            return notify("No se pudo leer el estado; sin cambios")

        val open = Regex("""(?:A=\d+:|realActivity=\{?|cmp=)([\w.]+)""")
            .findAll(recents.second).map { it.groupValues[1] }.toMutableSet()
        Regex(""" ([\w.]+)/""").findAll(front.second).forEach { open.add(it.groupValues[1]) }
        // Apps con servicio visible (música, navegación, descargas)
        services.second.split("* ServiceRecord").filter { "isForeground=true" in it }.forEach { block ->
            Regex("""packageName=([\w.]+)""").find(block)?.let { open.add(it.groupValues[1]) }
        }
        // El teclado activo nunca se restringe
        android.provider.Settings.Secure.getString(contentResolver, "default_input_method")
            ?.let { open.add(it.substringBefore('/')) }
        val running = ps.second.lines().map { it.trim().substringBefore(':') }.toSet()
        val skip = exceptions() + packageName
        val mine = guardPrefs().getStringSet("restricted", emptySet())!!.toMutableSet()

        for (app in packageManager.getInstalledApplications(0)) {
            val p = app.packageName
            if (app.flags and ApplicationInfo.FLAG_SYSTEM != 0) continue
            if (p in open || p in skip) {
                if (p in mine && shell("cmd appops set $p RUN_ANY_IN_BACKGROUND allow").first) mine.remove(p)
            } else if (p in running) {
                if (p !in mine) {
                    val mode = shell("cmd appops get $p RUN_ANY_IN_BACKGROUND")
                    // Si ya la restringiste a mano, se respeta
                    if (mode.first && "ignore" !in mode.second &&
                        shell("cmd appops set $p RUN_ANY_IN_BACKGROUND ignore").first) mine.add(p)
                }
                shell("am kill $p")
            }
        }
        guardPrefs().edit().putStringSet("restricted", mine).commit()
        notify("Apps restringidas: ${mine.size}")
    }

    private fun restore() {
        val left = guardPrefs().getStringSet("restricted", emptySet())!!
            .filterNot { shell("cmd appops set $it RUN_ANY_IN_BACKGROUND allow").first }.toSet()
        guardPrefs().edit().putStringSet("restricted", left).commit()
    }

    override fun onDestroy() {
        if (listening) unregisterReceiver(screenOff)
        active = false; worker?.interrupt()
    }
}

class Boot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (c.guardPrefs().getBoolean("on", false)) c.startForegroundService(Intent(c, Guard::class.java))
    }
}
