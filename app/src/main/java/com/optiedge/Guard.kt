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

    // Apps, sistema y procesos nativos, en grupos de 16
    private fun compactApps() {
        val start = android.os.SystemClock.elapsedRealtime()
        val apps = Regex("""ProcessRecord\{\w+ \d+:([^/\s}]+)/""")
            .findAll(shell("dumpsys activity processes | grep ProcessRecord").second)
            .map { it.groupValues[1] }.filter { it != "system" }.distinct().toList()
        val natives = shell("ps -A -o PID,RSS,NAME").second.lines().map { it.trim().split(Regex("\\s+")) }
            .filter { it.size == 3 && (it[1].toLongOrNull() ?: 0) > 0 && it[2] !in apps }.map { it[0] }
        val commands = apps.map { "am compact full $it" } + natives.map { "am compact native full $it" }
        var accepted = 0
        commands.chunked(16).forEach { group ->
            if (active) accepted += shell(group.joinToString(" ") { "$it >/dev/null 2>&1 && echo OK &" } + " wait")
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
                    try { Thread.sleep(if (guardPrefs().getBoolean("manage", false)) 5_000L else 60_000L) } catch (e: InterruptedException) { }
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

    // Detiene todo paquete en ejecución que esté cerrado, salvo lo imprescindible
    @Synchronized private fun cycle() {
        if (!Shizuku.pingBinder()) return notify("Esperando a Shizuku")
        if (guardPrefs().getBoolean("manage", false)) shell("device_config put activity_manager max_cached_processes 1")
        val recents = shell("dumpsys activity recents")
        val front = shell("dumpsys activity activities | grep ResumedActivity")
        val services = shell("dumpsys activity services | grep -E 'ServiceRecord|isForeground=true|packageName='")
        val ps = shell("ps -A -o NAME")
        if (!recents.first || !recents.second.contains("RECENT TASKS") || !front.first || !services.first || !ps.first)
            return notify("No se pudo leer el estado; sin cambios")
        val open = Regex("""(?:A=\d+:|realActivity=\{?|cmp=)([\w.]+)""")
            .findAll(recents.second).map { it.groupValues[1] }.toMutableSet()
        Regex(""" ([\w.]+)/""").findAll(front.second).forEach { open.add(it.groupValues[1]) }
        services.second.split("* ServiceRecord").filter { "isForeground=true" in it }.forEach { block ->
            Regex("""packageName=([\w.]+)""").find(block)?.let { open.add(it.groupValues[1]) }
        }
        // Teclado, inicio, accesibilidad y lectores de notificaciones en uso
        listOf("default_input_method", "enabled_accessibility_services", "enabled_notification_listeners").forEach { key ->
            android.provider.Settings.Secure.getString(contentResolver, key)?.split(':')
                ?.forEach { open.add(it.substringBefore('/')) }
        }
        packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            ?.activityInfo?.let { open.add(it.packageName) }
        val running = ps.second.lines().map { it.trim().substringBefore(':') }.toSet()
        val essential = listOf("android", "com.android.systemui", "com.android.settings", "com.android.shell",
            "com.android.phone", "com.android.providers.", "com.android.bluetooth", "com.android.nfc",
            "com.android.networkstack", "com.android.deskclock", "com.google.android.deskclock",
            "com.google.android.gms", "com.google.android.gsf", "com.google.android.permissioncontroller",
            "com.google.android.webview", "com.google.android.networkstack", "com.qualcomm", "com.qti",
            "moe.shizuku", packageName)
        val skip = exceptions()
        var stopped = 0
        for (app in packageManager.getInstalledApplications(0)) {
            if (!active) return
            val p = app.packageName
            if (p !in running || p in open || p in skip || app.uid % 100000 < 10000) continue
            if (essential.any { p == it || (it != "android" && p.startsWith(it)) }) continue
            if (shell("am force-stop $p").first) stopped++
        }
        restore()
        notify("Detenidas en la última revisión: $stopped")
    }
    // Devuelve el segundo plano a las apps que versiones anteriores restringieron
    private fun restore() {
        val pending = guardPrefs().getStringSet("restricted", emptySet())!!
        if (pending.isEmpty()) return
        val left = pending.filterNot { shell("cmd appops set $it RUN_ANY_IN_BACKGROUND allow").first }.toSet()
        guardPrefs().edit().putStringSet("restricted", left).commit()
    }

    override fun onDestroy() {
        if (listening) unregisterReceiver(screenOff)
        active = false; worker?.interrupt()
        super.onDestroy()
    }
}

class Boot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (c.guardPrefs().getBoolean("on", false)) c.startForegroundService(Intent(c, Guard::class.java))
    }
}
