package com.optiedge

import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.*
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var box: LinearLayout
    private val prefs by lazy { getSharedPreferences("original", MODE_PRIVATE) }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 32) }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(box) })
        button("Conectar Shizuku") { connect() }
        button("Analizar dispositivo") { analyze() }
        button("Limpiar cachés") { run("pm trim-caches 999G") }
        button("Optimizar apps compiladas (tarda varios minutos)") { run("cmd package compile -m speed-profile -a") }
        tweak("Animaciones rápidas (0.5x)", "global",
            listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale"), "0.5")
        tweak("Forzar 144 Hz (gasta más batería)", "system",
            listOf("peak_refresh_rate", "min_refresh_rate"), "144.0")
        button("Activar/desactivar apps y servicios") { packages() }
    }

    private fun button(t: String, f: () -> Unit) =
        box.addView(Button(this).apply { text = t; setOnClickListener { f() } })

    private fun ready() = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Exception) { false }

    private fun connect() {
        if (!Shizuku.pingBinder()) toast("Inicia Shizuku primero")
        else if (ready()) toast("Ya está conectado") else Shizuku.requestPermission(1)
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun sh(cmd: String): Pair<Boolean, String> = try {
        val m = Shizuku::class.java.getDeclaredMethod("newProcess",
            Array<String>::class.java, Array<String>::class.java, String::class.java)
        m.isAccessible = true
        val p = m.invoke(null, arrayOf("sh", "-c", "($cmd) 2>&1"), null, null) as Process
        val out = p.inputStream.bufferedReader().readText().trim()
        (p.waitFor() == 0) to out
    } catch (e: Exception) { false to e.toString() }

    private fun io(work: () -> Pair<Boolean, String>, done: (Boolean, String) -> Unit) {
        if (!ready()) return toast("Conecta Shizuku primero")
        toast("Trabajando…")
        thread { val r = work(); runOnUiThread { done(r.first, r.second) } }
    }

    private fun show(title: String, body: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(body)
            .setPositiveButton("Cerrar", null)
            .setNeutralButton("Compartir") { _, _ ->
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, body.take(100000)), title))
            }.show()
    }

    private fun run(cmd: String) = io({ sh(cmd) }) { ok, out -> show(if (ok) "Listo" else "Error", out) }

    private fun analyze() = io({
        val parts = listOf(
            "SISTEMA" to "getprop ro.product.model; getprop ro.build.version.release; uptime",
            "BATERÍA" to "dumpsys battery",
            "MEMORIA" to "cat /proc/meminfo | head -8",
            "ALMACENAMIENTO" to "df -h /data",
            "TEMPERATURA" to "dumpsys thermalservice | head -40",
            "PROCESOS" to "top -b -n 1 -m 15",
            "APPS DE USUARIO" to "pm list packages -3",
            "DESACTIVADAS" to "pm list packages -d")
        true to parts.joinToString("\n\n") { "== ${it.first} ==\n${sh(it.second).second}" }
    }) { _, out -> show("Informe", out) }

    // Guarda el valor original para restaurarlo al apagar el interruptor
    private fun tweak(label: String, ns: String, keys: List<String>, value: String) {
        val sw = Switch(this).apply { text = label; setPadding(0, 24, 0, 24); isChecked = prefs.getBoolean(label, false) }
        sw.setOnClickListener {
            val on = sw.isChecked
            io({
                val results = keys.map { k ->
                    if (on) {
                        if (!prefs.contains(k)) {
                            val old = sh("settings get $ns $k")
                            if (!old.first) return@map old
                            prefs.edit().putString(k, old.second).commit()
                        }
                        sh("settings put $ns $k $value")
                    } else {
                        val old = prefs.getString(k, "null")
                        sh(if (old == "null") "settings delete $ns $k" else "settings put $ns $k $old")
                    }
                }
                results.all { it.first } to results.joinToString("\n") { it.second }
            }) { ok, out ->
                if (ok) {
                    val e = prefs.edit().putBoolean(label, on)
                    if (!on) keys.forEach { e.remove(it) }
                    e.apply()
                } else { sw.isChecked = !on; show("Error", out) }
            }
        }
        box.addView(sw)
    }

    private val critical = listOf("android", "com.android.systemui", "com.android.settings",
        "com.android.phone", "com.android.providers.", "com.google.android.gms", "com.google.android.gsf",
        "com.google.android.permissioncontroller", "com.google.android.packageinstaller",
        "com.google.android.inputmethod", "com.motorola.launcher", "com.google.android.webview",
        "moe.shizuku", "com.optiedge", "com.android.shell")

    private fun packages() {
        val input = EditText(this).apply { hint = "Filtrar (ej: motorola, facebook). Vacío = todo" }
        AlertDialog.Builder(this).setView(input).setPositiveButton("Buscar") { _, _ ->
            val q = input.text.toString().trim()
            var off = emptySet<String>()
            io({
                off = sh("pm list packages -d").second.lines().map { it.removePrefix("package:") }.toSet()
                sh("pm list packages")
            }) { ok, out ->
                if (!ok) return@io show("Error", out)
                val list = out.lines().map { it.removePrefix("package:") }
                    .filter { p -> p.contains(q, true) && critical.none { p == it || (it != "android" && p.startsWith(it)) } }
                    .sorted()
                val names = list.map { (if (it in off) "⛔ " else "✅ ") + it }.toTypedArray()
                AlertDialog.Builder(this).setTitle("Toca para cambiar")
                    .setItems(names) { _, i -> confirm(list[i], list[i] in off) }
                    .setNegativeButton("Cerrar", null).show()
            }
        }.show()
    }

    private fun confirm(pkg: String, disabled: Boolean) {
        AlertDialog.Builder(this).setTitle(if (disabled) "¿Activar?" else "¿Desactivar?")
            .setMessage(pkg + if (disabled) "" else "\n\nAlgunas funciones podrían dejar de funcionar.")
            .setPositiveButton("Sí") { _, _ ->
                run(if (disabled) "pm enable $pkg" else "pm disable-user --user 0 $pkg")
            }.setNegativeButton("No", null).show()
    }
}
