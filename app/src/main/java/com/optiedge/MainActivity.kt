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
        listOf("🏠 Inicio" to ::home, "⚡ Ajustes" to ::tweaks, "📦 Apps" to ::apps, "📊 RAM" to ::memory).forEach { (t, page) ->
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
        val guard = Switch(this).apply {
            text = "🛡 Guardián: restringir apps cerradas"; setTextColor(Color.WHITE); textSize = 17f
            background = round(cardColor); setPadding(dp(16), dp(20), dp(16), dp(20))
            isChecked = guardPrefs().getBoolean("on", false)
        }
        guard.setOnClickListener {
            val intent = Intent(this, Guard::class.java)
            if (guard.isChecked && !ready()) { guard.isChecked = false; toast("Conecta Shizuku primero") }
            else {
                guardPrefs().edit().putBoolean("on", guard.isChecked).commit()
                if (guard.isChecked) {
                    requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 2)
                    thread { shell("cmd deviceidle whitelist +$packageName") }
                    startForegroundService(intent)
                } else stopService(intent)
            }
        }
        p.addView(guard)
        card(p, "✋ Excepciones del Guardián", "Apps que nunca se restringen") { chooseExceptions() }
        card(p, "🧹 Limpiar cachés", "Libera espacio temporal") { run("pm trim-caches 999G") }
        card(p, "🚀 Compilar apps", "Tarda varios minutos y puede calentar el móvil") { compileAll() }
        tweak(p, "Animaciones rápidas (0.5x)", "global",
            listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale"), "0.5")
        tweak(p, "Forzar 144 Hz (gasta más batería)", "system",
            listOf("peak_refresh_rate", "min_refresh_rate"), "144.0")
        tweak(p, "No buscar Wi-Fi con el Wi-Fi apagado", "global", listOf("wifi_scan_always_enabled"), "0")
        tweak(p, "No buscar Bluetooth con el Bluetooth apagado", "global", listOf("ble_scan_always_enabled"), "0")
    }

    private fun ready() = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Exception) { false }

    private fun connect() {
        if (!Shizuku.pingBinder()) toast("Inicia Shizuku primero")
        else if (ready()) toast("Ya está conectado") else Shizuku.requestPermission(1)
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun sh(cmd: String) = shell(cmd)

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

    // Base comunitaria UAD-ng, descargada al compilar el APK
    private val uad by lazy { org.json.JSONObject(assets.open("uad.json").bufferedReader().readText()) }
    private fun removal(p: String) = uad.optJSONObject(p)?.optString("removal") ?: ""

    // 0 esencial, 1 bloatware conocido, 2 posible bloatware, 3 instalada por ti
    private fun level(a: ApplicationInfo): Int {
        val p = a.packageName
        if (isCritical(p) || removal(p) == "Unsafe") return 0
        if (removal(p) == "Recommended") return 1
        if (a.flags and ApplicationInfo.FLAG_SYSTEM != 0) return 2
        val by = try { packageManager.getInstallSourceInfo(p).installingPackageName } catch (e: Exception) { null }
        if (by == null || by == "com.android.vending") return 3
        val preinstalled = try { packageManager.getApplicationInfo(by, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 }
            catch (e: PackageManager.NameNotFoundException) { false }
        return if (preinstalled && !by.contains("packageinstaller")) 2 else 3
    }

    private fun tag(p: String, level: Int) = when (level) {
        0 -> "🔒 Esencial"
        1 -> "🗑 Bloatware conocido"
        2 -> "🟡 Posible bloatware" + when (removal(p)) {
            "Advanced" -> " (puedes perder funciones)"
            "Expert" -> " (riesgo alto)"
            else -> " (sin verificar)"
        }
        else -> "👤 Instalada por ti"
    }

    private fun chooseExceptions() {
        val list = packageManager.getInstalledApplications(0)
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && it.packageName != packageName }
            .map { it.packageName to it.loadLabel(packageManager).toString() }.sortedBy { it.second.lowercase() }
        val chosen = exceptions().toMutableSet()
        AlertDialog.Builder(this).setTitle("No restringir")
            .setMultiChoiceItems(list.map { it.second }.toTypedArray(),
                BooleanArray(list.size) { list[it].first in chosen }) { _, i, on ->
                if (on) chosen.add(list[i].first) else chosen.remove(list[i].first)
            }
            .setPositiveButton("Guardar") { _, _ -> guardPrefs().edit().putStringSet("skip", chosen).apply() }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun apps() {
        content.removeAllViews()
        val root = column(); content.addView(root)
        root.addView(text("Apps", 28f, accent))
        val search = EditText(this).apply { hint = "🔍 Buscar por nombre"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY); isSingleLine = true }
        val onlyOff = CheckBox(this).apply { text = "Solo desactivadas"; setTextColor(Color.WHITE) }
        val list = ListView(this)
        val kind = RadioGroup(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("Todas", "Usuario", "Sistema").forEachIndexed { i, t ->
            kind.addView(RadioButton(this).apply { id = i + 1; text = t; setTextColor(Color.WHITE) })
        }
        kind.check(1)
        val known = CheckBox(this).apply { text = "Bloatware conocido"; setTextColor(Color.WHITE) }
        val possible = CheckBox(this).apply { text = "Posible bloatware"; setTextColor(Color.WHITE) }
        root.addView(search); root.addView(kind); root.addView(known); root.addView(possible); root.addView(onlyOff); root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        var all = listOf<ApplicationInfo>()
        var shown = listOf<ApplicationInfo>()
        var names = mapOf<String, String>()
        var levels = mapOf<String, Int>()
        val adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, old: View?, parent: ViewGroup): View {
                val a = shown[i]
                val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(10)) }
                row.addView(ImageView(this@MainActivity).apply { setImageDrawable(a.loadIcon(packageManager)) }, LinearLayout.LayoutParams(dp(40), dp(40)))
                row.addView(text("${names[a.packageName]}\n${a.packageName}" + (if (a.enabled) "" else "\n⛔ Desactivada") + "\n" + tag(a.packageName, levels[a.packageName]!!), 14f).apply { setPadding(dp(12), 0, 0, 0) })
                return row
            }
        }
        list.adapter = adapter
        fun filter() {
            val q = search.text.toString()
            shown = all.filter { (!onlyOff.isChecked || !it.enabled) &&
                (!(known.isChecked || possible.isChecked) || (known.isChecked && levels[it.packageName] == 1) || (possible.isChecked && levels[it.packageName] == 2)) &&
                (kind.checkedRadioButtonId == 1 || (kind.checkedRadioButtonId == 3) == (it.flags and ApplicationInfo.FLAG_SYSTEM != 0)) &&
                (names[it.packageName]!!.contains(q, true) || it.packageName.contains(q, true)) }
            adapter.notifyDataSetChanged()
        }
        fun load() {
            all = packageManager.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)
            names = all.associate { it.packageName to it.loadLabel(packageManager).toString() }
            levels = all.associate { it.packageName to level(it) }
            all = all.sortedBy { names[it.packageName]!!.lowercase() }
            filter()
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = filter()
            override fun afterTextChanged(s: Editable?) {}
        })
        onlyOff.setOnClickListener { filter() }
        known.setOnClickListener { filter() }
        possible.setOnClickListener { filter() }
        kind.setOnCheckedChangeListener { _, _ -> filter() }
        list.setOnItemClickListener { _, _, i, _ -> val app = shown[i]
            if (app.enabled && levels[app.packageName] == 0) show("Componente protegido", app.packageName)
            else confirm(app.packageName, !app.enabled) { load() } }
        list.setOnItemLongClickListener { _, _, i, _ -> actions(shown[i].packageName); true }
        root.addView(text("Mantén pulsada una app para detenerla o restringirla", 13f, Color.GRAY), 1)
        load()
    }

    private fun isCritical(p: String) = critical.any { p == it || (it != "android" && p.startsWith(it)) }

    private fun actions(pkg: String) {
        if (isCritical(pkg)) return toast("Componente protegido")
        val options = arrayOf("Detener ahora", "Restringir en segundo plano (puede perder notificaciones)", "Permitir en segundo plano")
        AlertDialog.Builder(this).setTitle(pkg).setItems(options) { _, i ->
            run(when (i) {
                0 -> "am force-stop $pkg"
                1 -> "cmd appops set $pkg RUN_ANY_IN_BACKGROUND ignore"
                else -> "cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow"
            })
        }.show()
    }

    private fun memory() {
        val p = page("Memoria")
        val info = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        val gb = 1073741824.0
        card(p, "🔄 Actualizar lista", "RAM disponible: %.1f de %.1f GB".format(info.availMem / gb, info.totalMem / gb)) { memory() }
        if (!ready()) { card(p, "🔌 Conectar Shizuku", "Necesario para ver el consumo") { connect() }; return }
        io({ sh("dumpsys meminfo") }, measurable = false) { ok, out ->
            val line = Regex("""^\s*([\d,]+)K: (\S+) \(pid""")
            val usage = out.substringAfter("Total PSS by process:").substringBefore("Total ").lines()
                .mapNotNull { line.find(it) }
                .groupBy({ it.groupValues[2].substringBefore(':') }, { it.groupValues[1].replace(",", "").toLong() })
                .mapValues { it.value.sum() }.entries.sortedByDescending { it.value }.take(30)
            if (!ok || usage.isEmpty()) show("No se pudo leer la memoria", out.take(3000))
            else usage.forEach { (name, kb) ->
                val label = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(name, 0)).toString() }
                    catch (e: PackageManager.NameNotFoundException) { null }
                card(p, "${label ?: name}  ·  ${kb / 1024} MB", if (label == null) "Proceso del sistema" else name) {
                    if (label != null) actions(name)
                }
                p.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100; progress = (kb * 100 / usage[0].value).toInt()
                })
            }
        }
    }

    private fun confirm(pkg: String, disabled: Boolean, after: () -> Unit) {
        AlertDialog.Builder(this).setTitle(if (disabled) "¿Activar?" else "¿Desactivar?")
            .setMessage(pkg + "\n\n" + tag(pkg, level(packageManager.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS))))
            .setNeutralButton("Buscar en internet") { _, _ ->
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/search?q=" + pkg)))
            }
            .setPositiveButton("Sí") { _, _ ->
                io({ sh(if (disabled) "pm enable $pkg" else "pm disable-user --user 0 $pkg") }) { ok, out ->
                    after(); show(if (ok) "Listo" else "Error", out)
                }
            }.setNegativeButton("No", null).show()
    }
}
