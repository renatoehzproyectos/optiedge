package com.optiedge

import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.*
import android.view.*
import android.os.Bundle
import android.widget.*
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var box: LinearLayout
    private val prefs by lazy { getSharedPreferences("original", MODE_PRIVATE) }

    private lateinit var content: FrameLayout
    private val accent = 0xFF7C9CFF.toInt()
    private val cardColor = 0xFF1C1F2A.toInt()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }
    private fun round(c: Int) = GradientDrawable().apply { setColor(c); cornerRadius = dp(18).toFloat() }
    private fun text(t: String, size: Float, c: Int = Color.WHITE) =
        TextView(this).apply { text = t; textSize = size; setTextColor(c) }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        content = FrameLayout(this)
        val nav = LinearLayout(this)
        listOf("🏠 Inicio" to ::home, "⚡ Ajustes" to ::tweaks, "📦 Apps" to ::apps).forEach { (t, page) ->
            nav.addView(Button(this, null, android.R.attr.borderlessButtonStyle).apply {
                text = t; isAllCaps = false; setOnClickListener { page() }
            }, LinearLayout.LayoutParams(0, dp(64), 1f))
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(0xFF10121A.toInt())
            addView(content, LinearLayout.LayoutParams(-1, 0, 1f)); addView(nav)
        })
        home()
    }

    private fun page(title: String): LinearLayout {
        val c = column()
        c.addView(text(title, 28f, accent))
        content.removeAllViews()
        content.addView(ScrollView(this).apply { addView(c) })
        return c
    }

    private fun card(parent: LinearLayout, title: String, sub: String, f: () -> Unit) {
        val c = column().apply { background = round(cardColor); setOnClickListener { f() } }
        c.addView(text(title, 18f)); c.addView(text(sub, 14f, Color.LTGRAY))
        parent.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
    }

    private fun home() {
        val p = page("OptiEdge")
        card(p, "🔌 Conectar Shizuku", if (ready()) "Conectado ✅" else "Toca para dar permiso") { connect() }
        card(p, "🔍 Analizar dispositivo", "Batería, memoria, temperatura y más") { analyze() }
    }

    private fun tweaks() {
        val p = page("Ajustes")
        card(p, "🧹 Limpiar cachés", "Libera espacio temporal") { run("pm trim-caches 999G") }
        card(p, "🚀 Compilar apps", "Tarda varios minutos y puede calentar el móvil") { compileAll() }
        tweak(p, "Animaciones rápidas (0.5x)", "global",
            listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale"), "0.5")
        tweak(p, "Forzar 144 Hz (gasta más batería)", "system",
            listOf("peak_refresh_rate", "min_refresh_rate"), "144.0")
    }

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

    @Volatile private var cancelled = false
    private var bar: ProgressBar? = null
    private var status: TextView? = null

    // Se llama desde el hilo de trabajo al completar cada paso
    private fun step(done: Int, total: Int, label: String) = runOnUiThread {
        val pct = if (total == 0) 100 else done * 100 / total
        bar?.progress = pct
        status?.text = "$pct %  ($done de $total)\n$label"
    }

    private fun io(work: () -> Pair<Boolean, String>, measurable: Boolean = true,
                   cancellable: Boolean = false, done: (Boolean, String) -> Unit) {
        if (!ready()) return toast("Conecta Shizuku primero")
        cancelled = false
        val view = column()
        val p = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; isIndeterminate = !measurable }
        val t = TextView(this).apply { textSize = 16f; text = if (measurable) "0 %" else "En curso (Android no informa el porcentaje)" }
        view.addView(t); view.addView(p)
        bar = if (measurable) p else null
        status = if (measurable) t else null
        val builder = AlertDialog.Builder(this).setTitle("Trabajando").setView(view).setCancelable(false)
        if (cancellable) builder.setNegativeButton("Detener") { _, _ -> cancelled = true; toast("Se detendrá tras la app actual") }
        val dialog = builder.show()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        thread {
            val r = work()
            runOnUiThread {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (!isDestroyed) { dialog.dismiss(); done(r.first, r.second) }
            }
        }
    }

    private fun compileAll() = io({
        val r = sh("pm list packages")
        if (!r.first) r else {
            val list = r.second.lines().map { it.removePrefix("package:") }
            var count = 0
            var failed = 0
            for (pkg in list) {
                if (cancelled) break
                step(count, list.size, pkg)
                if (!sh("cmd package compile -m speed-profile $pkg").first) failed++
                step(++count, list.size, pkg)
            }
            true to "Procesadas $count de ${list.size}. Con error: $failed."
        }
    }, cancellable = true) { ok, out -> show(if (ok) "Resultado" else "Error", out) }

    private fun show(title: String, body: String) {
        AlertDialog.Builder(this).setTitle(title).setMessage(body)
            .setPositiveButton("Cerrar", null)
            .setNeutralButton("Compartir") { _, _ ->
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, body.take(100000)), title))
            }.show()
    }

    private fun run(cmd: String) = io({ sh(cmd) }, measurable = false) { ok, out -> show(if (ok) "Listo" else "Error", out) }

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
        true to parts.mapIndexed { i, part ->
            step(i, parts.size, part.first)
            val out = sh(part.second).second
            step(i + 1, parts.size, part.first)
            "== ${part.first} ==\n$out"
        }.joinToString("\n\n")
    }) { _, out -> show("Informe", out) }

    // Guarda el valor original para restaurarlo al apagar el interruptor
    private fun tweak(parent: LinearLayout, label: String, ns: String, keys: List<String>, value: String) {
        val sw = Switch(this).apply { text = label; setTextColor(Color.WHITE); textSize = 17f; background = round(cardColor)
            setPadding(dp(16), dp(20), dp(16), dp(20)); isChecked = prefs.getBoolean(label, false) }
        sw.setOnClickListener {
            val on = sw.isChecked
            io({
                val results = keys.mapIndexed { i, k ->
                    step(i, keys.size, k)
                    if (on) {
                        if (!prefs.contains(k)) {
                            val old = sh("settings get $ns $k")
                            if (!old.first) return@mapIndexed old
                            prefs.edit().putString(k, old.second).commit()
                        }
                        sh("settings put $ns $k $value")
                    } else {
                        val old = prefs.getString(k, "null")
                        sh(if (old == "null") "settings delete $ns $k" else "settings put $ns $k $old")
                    }
                }
                step(keys.size, keys.size, "Terminado")
                results.all { it.first } to results.joinToString("\n") { it.second }
            }) { ok, out ->
                if (ok) {
                    val e = prefs.edit().putBoolean(label, on)
                    if (!on) keys.forEach { e.remove(it) }
                    e.apply()
                } else { sw.isChecked = !on; show("Error", out) }
            }
        }
        parent.addView(sw, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
    }

    private val critical = listOf("android", "com.android.systemui", "com.android.settings",
        "com.android.phone", "com.android.providers.", "com.google.android.gms", "com.google.android.gsf",
        "com.google.android.permissioncontroller", "com.google.android.packageinstaller",
        "com.google.android.inputmethod", "com.motorola.launcher", "com.google.android.webview",
        "moe.shizuku", "com.optiedge", "com.android.shell")

    private fun apps() {
        content.removeAllViews()
        val root = column(); content.addView(root)
        root.addView(text("Apps", 28f, accent))
        val search = EditText(this).apply { hint = "🔍 Buscar por nombre"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); isSingleLine = true }
        val onlyOff = CheckBox(this).apply { text = "Solo desactivadas"; setTextColor(Color.WHITE) }
        val list = ListView(this)
        root.addView(search); root.addView(onlyOff); root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        var all = listOf<ApplicationInfo>()
        var shown = listOf<ApplicationInfo>()
        var names = mapOf<String, String>()
        val adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val a = shown[i]
                val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(10)) }
                row.addView(ImageView(this@MainActivity).apply { setImageDrawable(a.loadIcon(packageManager)) }, LinearLayout.LayoutParams(dp(40), dp(40)))
                row.addView(text("${names[a.packageName]}\n${a.packageName}" + if (a.enabled) "" else "\n⛔ Desactivada", 14f).apply { setPadding(dp(12), 0, 0, 0) })
                return row
            }
        }
        list.adapter = adapter
        fun filter() {
            val q = search.text.toString()
            shown = all.filter { (!onlyOff.isChecked || !it.enabled) &&
                (names[it.packageName]!!.contains(q, true) || it.packageName.contains(q, true)) }
            adapter.notifyDataSetChanged()
        }
        fun load() {
            all = packageManager.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)
                .filter { a -> critical.none { a.packageName == it || (it != "android" && a.packageName.startsWith(it)) } }
            names = all.associate { it.packageName to it.loadLabel(packageManager).toString() }
            all = all.sortedBy { names[it.packageName]!!.lowercase() }
            filter()
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = filter()
            override fun afterTextChanged(s: Editable?) {}
        })
        onlyOff.setOnClickListener { filter() }
        list.setOnItemClickListener { _, _, i, _ -> confirm(shown[i].packageName, !shown[i].enabled) { load() } }
        load()
    }

    private fun confirm(pkg: String, disabled: Boolean, after: () -> Unit) {
        AlertDialog.Builder(this).setTitle(if (disabled) "¿Activar?" else "¿Desactivar?")
            .setMessage(pkg + if (disabled) "" else "\n\nAlgunas funciones podrían dejar de funcionar.")
            .setPositiveButton("Sí") { _, _ ->
                io({ sh(if (disabled) "pm enable $pkg" else "pm disable-user --user 0 $pkg") }) { ok, out ->
                    after(); show(if (ok) "Listo" else "Error", out)
                }
            }.setNegativeButton("No", null).show()
    }
}
