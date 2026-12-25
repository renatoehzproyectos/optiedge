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
    private val muted = 0xFF8A8F98.toInt()
    private val accent = 0xFF9DA8FF.toInt()
    private val cardColor = 0xFF1C1C21.toInt()
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(16), dp(16), dp(16)) }
    private fun round(c: Int): android.graphics.drawable.Drawable {
        fun shape(vararg colors: Int) = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors).apply { cornerRadius = dp(18).toFloat() }
        val rim = shape(0x24FFFFFF, 0x10FFFFFF)
        val body = shape(0xFF151619.toInt(), 0xFF121316.toInt())
        val layers = android.graphics.drawable.LayerDrawable(arrayOf(rim, body)).apply { setLayerInset(1, 1, 1, 1, 1) }
        return android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x22FFFFFF), layers, shape(c, c))
    }

    // Fondo con luz cenital y grano mate
    private fun backdrop(): android.graphics.drawable.Drawable {
        val random = java.util.Random(7)
        val pixels = IntArray(96 * 96) { Color.argb(random.nextInt(9), 255, 255, 255) }
        val grain = android.graphics.drawable.BitmapDrawable(resources,
            android.graphics.Bitmap.createBitmap(pixels, 96, 96, android.graphics.Bitmap.Config.ARGB_8888))
        grain.setTileModeXY(android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT)
        val light = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT; gradientRadius = dp(420).toFloat()
            setGradientCenter(0.2f, 0f); colors = intArrayOf(0xFF171A2B.toInt(), 0xFF08090A.toInt())
        }
        return android.graphics.drawable.LayerDrawable(arrayOf(light, grain))
    }
    private fun text(t: String, size: Float, c: Int = Color.WHITE) =
        TextView(this).apply {
            text = t; textSize = size; setTextColor(c); letterSpacing = if (size >= 28f) -0.02f else 0f
            if (size >= 17f) typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        ErrorLog.init(this)
        content = FrameLayout(this)
        val nav = LinearLayout(this)
        listOf(Triple("Opti", R.drawable.ic_bolt, ::home),
            Triple("Apps", R.drawable.ic_apps, ::apps), Triple("RAM", R.drawable.ic_memory, ::memory)).forEach { (t, icon, page) ->
            nav.addView(Button(this, null, android.R.attr.borderlessButtonStyle).apply {
                text = t; isAllCaps = false; setTextColor(Color.WHITE); textSize = 12f
                setCompoundDrawablesWithIntrinsicBounds(0, icon, 0, 0); alpha = if (t == "Opti") 1f else 0.5f
                setOnClickListener { for (i in 0 until nav.childCount) nav.getChildAt(i).alpha = 0.5f; alpha = 1f; page() }
            }, LinearLayout.LayoutParams(0, dp(64), 1f))
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; background = backdrop()
            addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
            nav.background = round(cardColor); nav.elevation = dp(12).toFloat(); nav.setPadding(dp(6), dp(4), dp(6), dp(4))
            addView(nav, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), dp(6), dp(16), dp(10)) })
        })
        home()
    }

    private var released = false

    // En segundo plano se sueltan las vistas e iconos; al volver se recrea Inicio
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) { content.removeAllViews(); released = true }
    }

    override fun onStart() {
        super.onStart()
        if (released) { released = false; home() }
    }

    private fun page(title: String): LinearLayout {
        val c = column()
        c.addView(text(title, 34f, Color.WHITE))
        content.removeAllViews()
        content.addView(ScrollView(this).apply { addView(c); alpha = 0f; animate().alpha(1f).setDuration(180) })
        return c
    }

    private fun card(parent: LinearLayout, title: String, sub: String, f: () -> Unit) {
        val c = column().apply { if (parent.background == null) background = round(cardColor); setOnClickListener { f() } }
        c.setOnTouchListener { v, e ->
            val down = e.action == MotionEvent.ACTION_DOWN
            if (down || e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL)
                v.animate().scaleX(if (down) 0.975f else 1f).scaleY(if (down) 0.975f else 1f).setDuration(110).start()
            false
        }
        c.addView(text(title, 16f).apply {
            setCompoundDrawablesWithIntrinsicBounds(iconFor(title), 0, 0, 0); compoundDrawablePadding = dp(12)
        }); c.addView(text(sub, 14f, muted))
        parent.addView(c, LinearLayout.LayoutParams(-1, -2).apply { if (parent.background == null) topMargin = dp(12) })
    }

    private fun iconFor(t: String) = when {
        "Conectar" in t -> R.drawable.ic_link
        "Analizar" in t -> R.drawable.ic_search
        "cachés" in t -> R.drawable.ic_trash
        "Compilar" in t -> R.drawable.ic_bolt
        "Guardián" in t && "Excepciones" !in t -> R.drawable.ic_shield
        "Excepciones" in t -> R.drawable.ic_list
        "Compactar" in t -> R.drawable.ic_compress
        "Red y ping" in t || "Medir" in t -> R.drawable.ic_link
        "Actualizar" in t || "normalidad" in t -> R.drawable.ic_refresh
        else -> R.drawable.ic_memory
    }

    private fun errorLog() {
        val p = page("Errores")
        val log = ErrorLog.read()
        card(p, "Copiar registro", "Pégalo en el chat para revisarlo") {
            getSystemService(android.content.ClipboardManager::class.java)
                .setPrimaryClip(android.content.ClipData.newPlainText("OptiEdge", ErrorLog.read()))
            toast("Copiado")
        }
        card(p, "Borrar registro", "Empezar de cero") { ErrorLog.clear(); errorLog() }
        p.addView(text(log.ifEmpty { "Sin errores registrados" }, 12f, muted).apply {
            setTextIsSelectable(true); setPadding(0, dp(16), 0, 0)
        })
    }

    // Arco animado con el porcentaje de RAM en uso
    private fun gauge(percent: Int) = object : View(this) {
        private var shown = 0f
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            android.animation.ValueAnimator.ofFloat(0f, percent.toFloat()).apply {
                duration = 900; interpolator = android.view.animation.DecelerateInterpolator()
                addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            }.start()
        }
        override fun onDraw(c: android.graphics.Canvas) {
            val r = height / 2f - dp(14); val x = width / 2f; val y = height / 2f
            paint.style = android.graphics.Paint.Style.STROKE; paint.strokeWidth = dp(10).toFloat()
            paint.strokeCap = android.graphics.Paint.Cap.ROUND
            paint.color = 0x18FFFFFF; c.drawArc(x - r, y - r, x + r, y + r, 135f, 270f, false, paint)
            paint.color = accent; c.drawArc(x - r, y - r, x + r, y + r, 135f, 2.7f * shown, false, paint)
            paint.style = android.graphics.Paint.Style.FILL; paint.textAlign = android.graphics.Paint.Align.CENTER
            paint.color = Color.WHITE; paint.textSize = dp(46).toFloat(); c.drawText("${shown.toInt()}%", x, y + dp(12), paint)
            paint.color = muted; paint.textSize = dp(13).toFloat(); c.drawText("RAM en uso", x, y + dp(36), paint)
        }
    }

    private fun group(parent: LinearLayout, title: String): LinearLayout {
        parent.addView(text(title, 11f, muted).apply { letterSpacing = 0.12f; setPadding(dp(4), dp(20), 0, dp(6)) })
        val g = column().apply {
            background = round(cardColor); setPadding(0, 0, 0, 0); elevation = 0f
            dividerDrawable = android.graphics.drawable.InsetDrawable(GradientDrawable().apply { setColor(0x18FFFFFF); setSize(0, 2) }, dp(52), 0, 0, 0)
            showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        }
        parent.addView(g, LinearLayout.LayoutParams(-1, -2))
        return g
    }

    private fun home() {
        val p = page("Opti")
        // Pestaña oculta: tocar el título 5 veces
        var taps = 0
        p.getChildAt(0).setOnClickListener { if (++taps >= 5) { taps = 0; errorLog() } }
        val search = EditText(this).apply {
            hint = "Buscar herramienta"; isSingleLine = true; setTextColor(Color.WHITE); setHintTextColor(muted)
            background = round(cardColor); setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        p.addView(search, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })

        val info = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        val disk = android.os.StatFs(filesDir.path)
        val used = 100 - disk.availableBytes * 100 / disk.totalBytes
        val percent = ((info.totalMem - info.availMem) * 100 / info.totalMem).toInt()
        p.addView(gauge(percent), LinearLayout.LayoutParams(-1, dp(210)).apply { topMargin = dp(16) })
        val metrics = LinearLayout(this)
        listOf("%.1f GB".format(info.availMem / 1073741824.0) to "RAM disponible", "$used %" to "Almacenamiento usado")
            .forEach { (value, label) ->
                val m = column()
                m.background = round(cardColor); m.elevation = 0f
                m.addView(text(value, 30f)); m.addView(text(label, 13f, muted))
                metrics.addView(m, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(14), dp(4), 0) })
            }
        p.addView(metrics)

        card(group(p, "RESTAURAR"), "Volver a la normalidad", "Activa todas las apps y deshace los cambios de OptiEdge") { askRestore() }

        val tools = group(p, "HERRAMIENTAS")
        val actions = listOf<Triple<String, String, () -> Unit>>(
            Triple("Conectar Shizuku", if (ready()) "Conectado" else "Toca para dar permiso", { connect() }),
            Triple("Analizar dispositivo", "Batería, memoria y temperatura", { analyze() }),
            Triple("Limpiar cachés", "Libera espacio temporal", { run("pm trim-caches 999G") }),
            Triple("Compactar RAM", "Comprime procesos sin cerrarlos", { compact() }))
        fun show(q: String) {
            tools.removeAllViews()
            actions.filter { it.first.contains(q, true) || it.second.contains(q, true) }
                .forEach { card(tools, it.first, it.second, it.third) }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = show(s.toString())
            override fun afterTextChanged(s: Editable?) {}
        })
        show("")
        tweaks(p)
    }

    private fun tweaks(root: LinearLayout) {
        var p = group(root, "OPTIMANAGE")
        val manage = Switch(this).apply {
            text = "OptiManage (máximo, cada 5 s)"; setTextColor(Color.WHITE); textSize = 18f
            setPadding(dp(16), dp(20), dp(16), dp(20)); isChecked = guardPrefs().getBoolean("manage", false)
        }
        manage.setOnClickListener {
            if (!manage.isChecked) setManage(false)
            else if (!ready()) { manage.isChecked = false; toast("Conecta Shizuku primero") }
            else AlertDialog.Builder(this).setTitle("¿Activar OptiManage?")
                .setMessage("Forzará la detención de apps cerradas, incluidas apps del sistema. Las detenidas no enviarán avisos, mensajes ni alarmas hasta que las abras. Gasta más batería. Revisa antes las Excepciones.")
                .setPositiveButton("Activar") { _, _ -> setManage(true) }
                .setNegativeButton("Cancelar") { _, _ -> manage.isChecked = false }
                .setOnCancelListener { manage.isChecked = false }.show()
        }
        p.addView(manage)
        p = group(root, "PROTECCIÓN")
        val guard = Switch(this).apply {
            text = "Guardián: restringir apps cerradas"; setTextColor(Color.WHITE); textSize = 17f
            setPadding(dp(16), dp(20), dp(16), dp(20))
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
        card(p, "Limitar apps en caché", "Menos RAM a cambio de más recargas") { cacheLimit() }
        card(p, "Compactar cada cierto tiempo", "Requiere el Guardián encendido") { chooseInterval() }
        card(p, "Estado del compresor", "Comprueba en vivo que está funcionando") { compressorStatus() }
        card(p, "Red y ping", "Medir y ajustar Wi-Fi y datos") { network() }
        card(p, "Excepciones del Guardián", "Apps que nunca se restringen") { chooseExceptions() }
        p = group(root, "RENDIMIENTO Y MEMORIA")
        card(p, "Compilar apps", "Tarda varios minutos y puede calentar el móvil") { compileAll() }
        p = group(root, "PANTALLA Y BATERÍA")
        tweak(p, "Animaciones rápidas (0.5x)", "global",
            listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale"), "0.5")
        tweak(p, "Forzar 144 Hz (gasta más batería)", "system",
            listOf("peak_refresh_rate", "min_refresh_rate"), "144.0")
        tweak(p, "No buscar Wi-Fi con el Wi-Fi apagado", "global", listOf("wifi_scan_always_enabled"), "0")
        tweak(p, "No buscar Bluetooth con el Bluetooth apagado", "global", listOf("ble_scan_always_enabled"), "0")
    }

    private fun askRestore() {
        if (!ready()) return toast("Conecta Shizuku primero")
        AlertDialog.Builder(this).setTitle("¿Volver a la normalidad?")
            .setMessage("Se activarán TODAS las apps desactivadas (también las que venían así de fábrica o que desactivaste tú), " +
                "se restaurarán las apps del sistema quitadas y se desharán los ajustes de OptiEdge. Puede tardar varios minutos.")
            .setPositiveButton("Restaurar todo") { _, _ -> restoreAll() }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun restoreAll() {
        // Primero se apaga el Guardián para que no vuelva a cambiar nada
        val g = guardPrefs()
        g.edit().putBoolean("on", false).putBoolean("manage", false).putBoolean("wasOn", false)
            .putInt("every", 0).putInt("wasEvery", 0).commit()
        stopService(Intent(this, Guard::class.java))

        io({
            val failed = mutableListOf<String>()
            fun attempt(cmd: String): Boolean {
                val ok = sh(cmd).first
                if (!ok) failed.add(cmd)
                return ok
            }
            fun packages(cmd: String) = sh(cmd).let { r ->
                if (!r.first) failed.add(cmd)
                r.second.lines().filter { it.startsWith("package:") }.map { it.removePrefix("package:").trim() }.toSet()
            }
            step(0, 1, "Deteniendo el Guardián")
            Thread.sleep(3000)

            // 1. Apps quitadas y desactivadas
            val present = packages("pm list packages --user 0")
            val removed = if (present.isEmpty()) emptyList() else (packages("pm list packages -u --user 0") - present).toList()
            var restored = 0
            removed.forEachIndexed { i, p ->
                step(i, removed.size, "Restaurando $p")
                if (sh("cmd package install-existing --user 0 $p").first) restored++ else failed.add("restaurar $p")
            }
            val disabled = packages("pm list packages -d --user 0").toList()
            var enabled = 0
            disabled.forEachIndexed { i, p ->
                step(i, disabled.size, "Activando $p")
                if (attempt("pm enable --user 0 $p")) enabled++
            }

            // 2. Segundo plano permitido para todas
            val blocked = sh("cmd appops query-op --user 0 RUN_ANY_IN_BACKGROUND ignore").let { r ->
                if (!r.first) failed.add("consultar apps restringidas")
                r.second.lines().map { it.trim() }.filter { it.matches(Regex("[\\w.]+")) && '.' in it }
            }
            val pending = (blocked + g.getStringSet("restricted", emptySet())!!).distinct()
            pending.forEachIndexed { i, p ->
                step(i, pending.size, "Permitiendo $p")
                attempt("cmd appops set $p RUN_ANY_IN_BACKGROUND allow")
            }
            g.edit().remove("restricted").commit()

            // 3. Ajustes del sistema
            step(0, 1, "Restaurando ajustes")
            attempt("cmd deviceidle whitelist -$packageName")
            attempt("cmd wifi force-low-latency-mode disabled")
            attempt("cmd netpolicy set restrict-background false")

            val cacheTarget = "activity_manager max_cached_processes"
            val cache = prefs.getString("cachedLimit", "null")
            attempt(if (cache == "null") "device_config delete $cacheTarget" else "device_config put $cacheTarget $cache")

            fun put(ns: String, key: String, v: String) =
                attempt(if (v == "null") "settings delete $ns $key" else "settings put $ns $key $v")

            // Valor guardado; si no existe (app reinstalada), solo se toca lo que coincide con OptiEdge
            fun original(ns: String, key: String, ours: String, normal: String) {
                val old = prefs.getString(key, null)
                if (old != null) put(ns, key, old)
                else if (sh("settings get $ns $key").second == ours) put(ns, key, normal)
            }
            listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")
                .forEach { original("global", it, "0.5", "1.0") }
            listOf("peak_refresh_rate", "min_refresh_rate").forEach { original("system", it, "144.0", "null") }
            listOf("wifi_scan_always_enabled", "ble_scan_always_enabled").forEach { original("global", it, "0", "1") }

            val dnsMode = prefs.getString("dnsMode", null)
            if (dnsMode != null) {
                put("global", "private_dns_specifier", prefs.getString("dnsHost", "null")!!)
                put("global", "private_dns_mode", dnsMode)
            } else if (sh("settings get global private_dns_specifier").second in listOf("one.one.one.one", "dns.google")) {
                put("global", "private_dns_specifier", "null")
                put("global", "private_dns_mode", "opportunistic")
            }

            // Los originales solo se olvidan si no hubo fallos, para poder reintentar
            if (failed.isEmpty()) prefs.edit().clear().commit()

            // 4. Apps detenidas (pm unstop no existe en todas las versiones) y compilación
            val all = packages("pm list packages --user 0").toList()
            all.forEachIndexed { i, p ->
                if (cancelled) return@forEachIndexed
                step(i, all.size, "Reactivando y restableciendo $p")
                sh("pm help | grep -q unstop && pm unstop --user 0 $p; true")
                sh("cmd package compile --reset $p >/dev/null 2>&1; true")
            }

            failed.isEmpty() to "Apps activadas: $enabled de ${disabled.size}\n" +
                "Apps del sistema restauradas: $restored de ${removed.size}\n" +
                "Segundo plano revisado: ${pending.size}\n" +
                (if (cancelled) "La última fase se detuvo antes de terminar.\n" else "") +
                (if (failed.isEmpty()) "Sin fallos." else "No se pudo (${failed.size}):\n" + failed.joinToString("\n")) +
                "\n\nReinicia el teléfono y abre las apps cuyos avisos o alarmas quieras recuperar."
        }, cancellable = true) { ok, out ->
            home()
            show(if (ok) "Teléfono restaurado" else "Restaurado con fallos", out)
        }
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
        val sw = Switch(this).apply { text = label; setTextColor(Color.WHITE); textSize = 17f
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
        parent.addView(sw, LinearLayout.LayoutParams(-1, -2))
    }

    private val critical = listOf("android", "com.android.systemui", "com.android.settings",
        "com.android.phone", "com.android.providers.", "com.google.android.gms", "com.google.android.gsf",
        "com.google.android.permissioncontroller", "com.google.android.packageinstaller", "com.motorola.launcher", "com.google.android.webview",
        "moe.shizuku", "com.optiedge", "com.android.shell")

    // Base comunitaria UAD-ng, descargada al compilar el APK
    // Solo se conserva paquete -> recomendación; el JSON completo se libera
    private val uad: Map<String, String> by lazy {
        val json = org.json.JSONObject(assets.open("uad.json").bufferedReader().use { it.readText() })
        json.keys().asSequence().associateWith { json.getJSONObject(it).optString("removal").intern() }
    }
    private fun removal(p: String) = uad[p] ?: ""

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
        0 -> "Esencial"
        1 -> "Bloatware conocido"
        2 -> "Posible bloatware" + when (removal(p)) {
            "Advanced" -> " (puedes perder funciones)"
            "Expert" -> " (riesgo alto)"
            else -> " (sin verificar)"
        }
        else -> "Instalada por ti"
    }

    private fun freeMb(): Long {
        val m = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(m)
        return m.availMem / 1048576
    }

    private fun compact() = io({
        val before = freeMb()
        // Solo los procesos de apps que ActivityManager conoce
        val ps = sh("dumpsys activity processes | grep ProcessRecord")
        if (!ps.first) ps else {
            val list = Regex("""ProcessRecord\{\w+ \d+:([^/\s}]+)/""").findAll(ps.second)
                .map { it.groupValues[1] }.filter { it != "system" }.distinct().toList()
            // Grupos de 8 en paralelo; dentro de cada app se mantiene el orden
            var ok = 0
            var sent = 0
            list.chunked(8).forEach { group ->
                step(sent, list.size, group.first())
                ok += sh(group.joinToString(" ") {
                    "(am send-trim-memory $it COMPLETE >/dev/null 2>&1; am compact full $it >/dev/null 2>&1 && echo OK) &"
                } + " wait").second.lines().count { it == "OK" }
                sent += group.size
                step(sent, list.size, group.last())
            }
            // Extras: si el sistema no los admite, quedan en el registro de errores
            step(list.size, list.size, "Compactando procesos del sistema")
            sh("am compact system")
            // Nativos: por PID. Se omiten hilos del kernel (RSS 0) y las apps ya compactadas
            val natives = sh("ps -A -o PID,RSS,NAME").second.lines().map { it.trim().split(Regex("\\s+")) }
                .filter { it.size == 3 && (it[1].toLongOrNull() ?: 0) > 0 && it[2] !in list }
            var nativeOk = 0
            var nativeSent = 0
            natives.chunked(8).forEach { group ->
                step(nativeSent, natives.size, group.first()[2])
                nativeOk += sh(group.joinToString(" ") {
                    "(am compact native full ${it[0]} >/dev/null 2>&1 && echo OK) &"
                } + " wait").second.lines().count { it == "OK" }
                nativeSent += group.size
                step(nativeSent, natives.size, group.last()[2])
            }
            Thread.sleep(3000)
            true to "Apps aceptadas: $ok de ${list.size}\nNativos aceptados: $nativeOk de ${natives.size}\nRAM disponible antes: $before MB\nDespués: ${freeMb()} MB"
        }
    }) { ok, out -> show(if (ok) "Resultado" else "Error", out) }

    private fun cacheLimit() {
        val options = arrayOf("32 apps (moderado)", "16 apps (agresivo)", "Restaurar original", "1 (mínimo)")
        AlertDialog.Builder(this).setTitle("Máximo de apps en caché").setItems(options) { _, i ->
            io({
                val key = "cachedLimit"
                val target = "activity_manager max_cached_processes"
                if (i == 2) {
                    val old = prefs.getString(key, null)
                    if (old == null) false to "No hay cambios guardados" else {
                        val r = sh(if (old == "null") "device_config delete $target" else "device_config put $target $old")
                        if (r.first) prefs.edit().remove(key).commit()
                        r
                    }
                } else {
                    val old = sh("device_config get $target")
                    if (!old.first) old else {
                        if (!prefs.contains(key)) prefs.edit().putString(key, old.second).commit()
                        sh("device_config put $target ${if (i == 0) 32 else if (i == 1) 16 else 1}")
                    }
                }
            }, measurable = false) { ok, out -> show(if (ok) "Listo" else "Error", out) }
        }.show()
    }

    private fun setManage(on: Boolean) {
        val g = guardPrefs()
        val target = "activity_manager max_cached_processes"
        io({
            if (on) {
                if (!prefs.contains("cachedLimit")) {
                    val old = sh("device_config get $target")
                    if (old.first) prefs.edit().putString("cachedLimit", old.second).commit()
                }
                g.edit().putBoolean("wasOn", g.getBoolean("on", false)).putInt("wasEvery", g.getInt("every", 0))
                    .putBoolean("manage", true).putBoolean("on", true).putInt("every", 5).commit()
                sh("cmd deviceidle whitelist +$packageName")
                sh("device_config put $target 1")
            } else {
                g.edit().putBoolean("manage", false).putBoolean("on", g.getBoolean("wasOn", false))
                    .putInt("every", g.getInt("wasEvery", 0)).commit()
                val old = prefs.getString("cachedLimit", "null")
                val r = sh(if (old == "null") "device_config delete $target" else "device_config put $target $old")
                if (r.first) prefs.edit().remove("cachedLimit").commit()
                r
            }
        }, measurable = false) { ok, out ->
            val intent = Intent(this, Guard::class.java)
            stopService(intent)
            if (g.getBoolean("on", false)) content.postDelayed({ startForegroundService(intent) }, 500)
            home()
            if (!ok) show("Error", out)
        }
    }

    private fun compressorStatus() {
        val p = page("Compresor")
        val state = text("", 22f)
        val detail = text("", 15f, muted)
        p.addView(state); p.addView(detail)
        val tick = object : Runnable {
            override fun run() {
                if (!state.isAttachedToWindow) return
                val g = guardPrefs()
                val last = g.getLong("lastRun", 0)
                val every = g.getInt("every", 0)
                val ago = (System.currentTimeMillis() - last) / 1000
                val on = g.getBoolean("on", false)
                val late = every > 0 && (last == 0L || ago > every * 2 + 60)
                state.text = if (!on) "Guardián apagado" else if (!ready()) "Sin Shizuku"
                    else if (every == 0) "Modo automático" else if (late) "Sin actividad reciente" else "Funcionando"
                state.setTextColor(if (on && ready() && !late) accent else 0xFFFFB74D.toInt())
                detail.text = if (last == 0L) "Todavía no hay compactaciones registradas" else
                    "Última: hace $ago s\nDuró: ${g.getLong("lastMs", 0) / 1000.0} s\nApps aceptadas: ${g.getInt("lastCount", 0)}\nTotal de veces: ${g.getInt("runs", 0)}\nRAM disponible ahora: ${freeMb()} MB"
                state.postDelayed(this, 1000)
            }
        }
        state.post(tick)
    }

    private fun network() {
        val p = page("Red")
        card(p, "Medir ping", "10 paquetes a tres destinos") {
            io({
                true to listOf("1.1.1.1", "8.8.8.8", "roblox.com").joinToString("\n\n") {
                    "$it\n" + sh("ping -c 10 -i 0.3 -W 2 $it").second.lines().takeLast(2).joinToString("\n")
                }
            }, measurable = false) { _, out -> show("Ping (min/promedio/máx)", out) }
        }
        card(p, "Modo juego: activar", "Wi-Fi de baja latencia y sin datos en segundo plano") {
            run("cmd wifi force-low-latency-mode enabled; cmd netpolicy set restrict-background true")
        }
        card(p, "Modo juego: desactivar", "Vuelve a lo normal") {
            run("cmd wifi force-low-latency-mode disabled; cmd netpolicy set restrict-background false")
        }
        card(p, "DNS privado", "Abre webs; no suele cambiar el ping del juego") { chooseDns() }
    }

    private fun chooseDns() {
        val names = arrayOf("Cloudflare", "Google", "Restaurar original")
        AlertDialog.Builder(this).setTitle("DNS privado").setItems(names) { _, i ->
            io({
                if (!prefs.contains("dnsMode")) prefs.edit()
                    .putString("dnsMode", sh("settings get global private_dns_mode").second)
                    .putString("dnsHost", sh("settings get global private_dns_specifier").second).commit()
                fun put(key: String, v: String) = sh(if (v == "null") "settings delete global $key" else "settings put global $key $v")
                if (i == 2) {
                    put("private_dns_specifier", prefs.getString("dnsHost", "null")!!)
                    put("private_dns_mode", prefs.getString("dnsMode", "null")!!)
                } else {
                    put("private_dns_specifier", if (i == 0) "one.one.one.one" else "dns.google")
                    put("private_dns_mode", "hostname")
                }
            }, measurable = false) { ok, out -> show(if (ok) "Listo" else "Error", out) }
        }.show()
    }

    private fun chooseInterval() {
        val seconds = listOf(0, 15, 30, 60, 120, 300)
        val names = arrayOf("Automático (poca RAM)", "15 segundos", "30 segundos", "1 minuto", "2 minutos", "5 minutos", "Personalizado")
        fun save(v: Int) {
            guardPrefs().edit().putInt("every", v).apply()
            toast(if (v == 0) "Modo automático" else "Cada $v segundos")
        }
        val now = guardPrefs().getInt("every", 0)
        AlertDialog.Builder(this).setTitle(if (now == 0) "Actual: automático" else "Actual: cada $now s")
            .setItems(names) { _, i ->
                if (i < seconds.size) save(seconds[i]) else {
                    val input = EditText(this).apply {
                        hint = "Segundos (mínimo 5)"; inputType = InputType.TYPE_CLASS_NUMBER
                    }
                    AlertDialog.Builder(this).setTitle("Intervalo en segundos").setView(input)
                        .setPositiveButton("Guardar") { _, _ ->
                            val v = input.text.toString().toIntOrNull()
                            if (v != null && v >= 5) save(v) else toast("Escribe 5 o más")
                        }.setNegativeButton("Cancelar", null).show()
                }
            }.show()
    }

    // Solo apps instaladas por ti; nunca OptiEdge, Shizuku ni el teclado o inicio en uso
    private fun batch() {
        content.removeAllViews()
        val root = column(); content.addView(root)
        root.addView(text("Selección", 34f, Color.WHITE))
        val apps = packageManager.getInstalledApplications(0)
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM == 0 && !isCritical(it.packageName) }
            .map { it.packageName to it.loadLabel(packageManager).toString() }.sortedBy { it.second.lowercase() }
        val list = ListView(this).apply {
            choiceMode = ListView.CHOICE_MODE_MULTIPLE
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_list_item_multiple_choice, apps.map { it.second })
        }
        fun selected() = apps.indices.filter { list.isItemChecked(it) }.map { apps[it] }
        fun button(t: String, f: () -> Unit) = root.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        button("Seleccionar todas / ninguna") {
            val all = list.checkedItemCount < apps.size
            apps.indices.forEach { list.setItemChecked(it, all) }
        }
        fun ask(title: String, work: (List<String>) -> Unit) {
            val s = selected()
            if (s.isEmpty()) return toast("Selecciona al menos una app")
            AlertDialog.Builder(this).setTitle("$title (${s.size})")
                .setMessage(s.joinToString("\n") { it.second })
                .setPositiveButton("Continuar") { _, _ -> work(s.map { it.first }) }
                .setNegativeButton("Cancelar", null).show()
        }
        button("Borrar temporales") { ask("Borrar cachés") { cleanApps(it) } }
        button("Desinstalar seleccionadas") { ask("Desinstalar y borrar sus datos") { removeApps(it) } }
        button("Buscar restos de apps borradas") { leftovers() }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun clearCache(p: String) =
        // pm borra la caché pero puede no responder: se lanza sin esperarlo
        sh("pm clear --cache-only $p </dev/null >/dev/null 2>&1 & timeout 20 rm -rf /sdcard/Android/data/$p/cache /sdcard/Android/data/$p/code_cache </dev/null >/dev/null 2>&1; sleep 2")

    private fun cleanApps(pkgs: List<String>) = io({
        var ok = 0
        pkgs.forEachIndexed { i, p ->
            step(i, pkgs.size, p)
            if (clearCache(p).first) ok++
        }
        step(pkgs.size, pkgs.size, "Terminado")
        true to "Sin errores en $ok de ${pkgs.size}. Los fallos quedan en el registro."
    }) { _, out -> show("Temporales", out) }

    private fun removeApps(pkgs: List<String>) = io({
        val total = pkgs.size * 3 + 1
        var done = 0
        pkgs.forEach { step(done++, total, "Deteniendo $it"); sh("am force-stop $it") }
        pkgs.forEach { step(done++, total, "Borrando caché de $it"); clearCache(it) }
        step(done++, total, "Liberando espacio"); sh("pm trim-caches 999G </dev/null >/dev/null 2>&1 & sleep 3")
        val failed = mutableListOf<String>()
        pkgs.forEach {
            step(done++, total, "Desinstalando $it")
            if ("Success" in sh("pm uninstall $it").second) sh("rm -rf /sdcard/Android/data/$it /sdcard/Android/obb/$it")
            else failed.add(it)
        }
        step(total, total, "Terminado")
        true to "Desinstaladas: ${pkgs.size - failed.size}" + if (failed.isEmpty()) "" else "\nNo se pudo: ${failed.joinToString()}"
    }) { _, out -> batch(); show("Resultado", out) }

    // Carpetas con nombre de paquete que ya no corresponde a ninguna app
    private fun leftovers() {
        var found = listOf<String>()
        io({
            val known = sh("pm list packages -u")
            if (!known.first || "package:com.android.shell" !in known.second) false to "No se pudo leer la lista de apps"
            else {
                val names = known.second.lines().map { it.removePrefix("package:").trim() }.toSet()
                found = sh("ls -d /sdcard/Android/data/* /sdcard/Android/obb/*").second.lines().filter {
                    val n = it.substringAfterLast('/')
                    it.startsWith("/sdcard/Android/") && n.matches(Regex("[A-Za-z]\\w*(\\.\\w+)+")) && n !in names
                }
                true to ""
            }
        }, measurable = false) { ok, out ->
            if (!ok) show("Error", out)
            else if (found.isEmpty()) show("Restos", "No se encontraron carpetas huérfanas")
            else AlertDialog.Builder(this).setTitle("¿Borrar ${found.size} carpetas?").setMessage(found.joinToString("\n"))
                .setPositiveButton("Borrar") { _, _ -> run("rm -rf " + found.joinToString(" ")) }
                .setNegativeButton("Cancelar", null).show()
        }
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
        root.addView(text("Apps", 34f, Color.WHITE))
        root.addView(Button(this).apply { text = "Gestionar varias apps"; setOnClickListener { batch() } })
        val search = EditText(this).apply { hint = "Buscar por nombre"; setTextColor(Color.WHITE); setHintTextColor(muted); isSingleLine = true }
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
                row.addView(text("${names[a.packageName]}\n${a.packageName}" + (if (!installed(a)) "\nQuitada (toca para restaurar)" else if (a.enabled) "" else "\nDesactivada") + "\n" + tag(a.packageName, levels[a.packageName]!!), 14f).apply { setPadding(dp(12), 0, 0, 0) })
                return row
            }
        }
        list.adapter = adapter
        fun filter() {
            val q = search.text.toString()
            shown = all.filter { (!onlyOff.isChecked || !it.enabled || !installed(it)) &&
                (!(known.isChecked || possible.isChecked) || (known.isChecked && levels[it.packageName] == 1) || (possible.isChecked && levels[it.packageName] == 2)) &&
                (kind.checkedRadioButtonId == 1 || (kind.checkedRadioButtonId == 3) == (it.flags and ApplicationInfo.FLAG_SYSTEM != 0)) &&
                (names[it.packageName]!!.contains(q, true) || it.packageName.contains(q, true)) }
            adapter.notifyDataSetChanged()
        }
        fun load() {
            all = packageManager.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES)
                .filter { installed(it) || it.flags and ApplicationInfo.FLAG_SYSTEM != 0 }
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
            if (!installed(app)) restoreApp(app.packageName) { load() }
            else if (app.enabled && levels[app.packageName] == 0) protectedApp(app.packageName) { load() }
            else confirm(app.packageName, !app.enabled) { load() } }
        list.setOnItemLongClickListener { _, _, i, _ -> actions(shown[i].packageName); true }
        root.addView(text("Mantén pulsada una app para detenerla o restringirla", 13f, muted), 1)
        load()
    }

    private fun isCritical(p: String) = inUse(p) || critical.any { p == it || (it != "android" && p.startsWith(it)) }

    // Teclado y pantalla de inicio que se están usando ahora
    private fun inUse(p: String): Boolean {
        val keyboard = android.provider.Settings.Secure.getString(contentResolver, "default_input_method")?.substringBefore('/')
        val home = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
            PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        return p == keyboard || p == home
    }

    // Desactivarlos puede dejar el teléfono inutilizable, así que no se pueden forzar
    private fun protectedApp(pkg: String, after: () -> Unit) {
        val never = setOf("android", "com.android.systemui", "com.android.settings", "com.android.shell",
            "com.optiedge", "moe.shizuku.privileged.api")
        if (inUse(pkg)) return show("En uso", "Es tu teclado o pantalla de inicio actual. Cambia a otro primero.")
        if (pkg in never) return show("No se puede forzar", "$pkg es imprescindible para el teléfono o para OptiEdge.")
        AlertDialog.Builder(this).setTitle("Componente protegido")
            .setMessage("$pkg\n\nForzar su desactivación puede romper funciones o impedir que el teléfono funcione bien.")
            .setPositiveButton("Forzar") { _, _ -> confirm(pkg, false, after) }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun actions(pkg: String) {
        if (isCritical(pkg)) return toast("Componente protegido")
        val options = mutableListOf("Detener ahora", "Restringir en segundo plano (puede perder notificaciones)", "Permitir en segundo plano")
        val updated = try {
            packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP != 0
        } catch (e: PackageManager.NameNotFoundException) { false }
        if (updated) options.add("Desinstalar actualizaciones (volver a la versión de fábrica)")
        AlertDialog.Builder(this).setTitle(pkg).setItems(options.toTypedArray()) { _, i ->
            if (i == 3) uninstallUpdates(pkg)
            else run(when (i) {
                0 -> "am force-stop $pkg"
                1 -> "cmd appops set $pkg RUN_ANY_IN_BACKGROUND ignore"
                else -> "cmd appops set $pkg RUN_ANY_IN_BACKGROUND allow"
            })
        }.show()
    }

    private fun uninstallUpdates(pkg: String) {
        AlertDialog.Builder(this).setTitle("¿Volver a la versión de fábrica?")
            .setMessage("$pkg\n\nSe pueden borrar todos los datos de la app. Play Store podría volver a actualizarla.")
            .setPositiveButton("Desinstalar actualizaciones") { _, _ -> run("pm uninstall-system-updates $pkg") }
            .setNegativeButton("Cancelar", null).show()
    }

    private fun memory() {
        val p = page("Memoria")
        val info = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        val gb = 1073741824.0
        card(p, "Actualizar lista", "RAM disponible: %.1f de %.1f GB".format(info.availMem / gb, info.totalMem / gb)) { memory() }
        if (!ready()) { card(p, "Conectar Shizuku", "Necesario para ver el consumo") { connect() }; return }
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

    private fun installed(a: ApplicationInfo) = a.flags and ApplicationInfo.FLAG_INSTALLED != 0

    private fun offerRemoval(pkg: String, after: () -> Unit) {
        val system = packageManager.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS)
            .flags and ApplicationInfo.FLAG_SYSTEM != 0
        if (!system) return show("No se puede desactivar", pkg)
        AlertDialog.Builder(this).setTitle("El sistema no permite desactivarla")
            .setMessage("$pkg\n\nPuedes intentar quitarla solo para tu usuario. Sigue en el sistema y se puede restaurar desde esta lista, pero podrías perder sus ajustes y datos.")
            .setPositiveButton("Quitar") { _, _ ->
                io({ sh("pm uninstall --user 0 $pkg") }, measurable = false) { ok, out ->
                    after(); show(if (ok && "Success" in out) "Quitada" else "Error", out)
                }
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun restoreApp(pkg: String, after: () -> Unit) {
        io({ sh("cmd package install-existing --user 0 $pkg") }, measurable = false) { ok, out ->
            after(); show(if (ok) "Restaurada" else "Error", out)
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
                    after()
                    if (!ok && "non-disable" in out) offerRemoval(pkg, after)
                    else show(if (ok) "Listo" else "Error", out)
                }
            }.setNegativeButton("No", null).show()
    }
}
