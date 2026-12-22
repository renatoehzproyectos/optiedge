package com.optiedge

// V: normalmente seguro si no la usas; A: pierdes una función; R: no desactivar
private val known = """
com.google.android.euicc|A|Gestiona la eSIM. No la desactives si usas o piensas usar eSIM
com.google.android.youtube|V|YouTube
com.google.android.apps.youtube.music|V|YouTube Music
com.google.android.apps.maps|A|Google Maps, navegación
com.google.android.gm|A|Gmail, correo y avisos
com.google.android.apps.photos|A|Google Fotos, galería y copia de seguridad
com.google.android.apps.docs|V|Google Drive
com.google.android.apps.tachyon|V|Google Meet, videollamadas
com.google.android.videos|V|Google TV
com.google.android.apps.wellbeing|A|Bienestar digital y modos de concentración
com.google.android.projection.gearhead|A|Android Auto
com.google.android.marvin.talkback|A|Lector de pantalla de accesibilidad
com.google.android.tts|A|Voz que lee texto en voz alta
com.google.android.googlequicksearchbox|A|App de Google, búsqueda y asistente
com.google.android.apps.messaging|A|Mensajes SMS y RCS
com.google.android.dialer|R|Teléfono y llamadas
com.android.chrome|A|Navegador Chrome
com.android.vending|R|Play Store, instalación y actualizaciones
com.android.bluetooth|R|Bluetooth
com.android.nfc|R|NFC y pagos sin contacto
com.android.stk|A|Menú de servicios de tu operadora (SIM)
com.android.printspooler|A|Sistema de impresión
com.android.bips|A|Servicio de impresión predeterminado
com.facebook.katana|V|Facebook
com.facebook.appmanager|V|Instala y actualiza apps de Facebook preinstaladas
com.facebook.services|V|Servicios en segundo plano de Facebook
com.facebook.system|V|Instalador de Facebook preinstalado
com.motorola.camera3|R|Cámara de Motorola
com.motorola.moto|A|App Moto: gestos y personalización
""".trim().lines().map { it.split("|") }.associate { it[0] to (it[1] to it[2]) }

// Reglas por nombre, de la más específica a la más general: texto|nivel|función
private val rules = """
gpudriver|R|Controlador gráfico (GPU) de Qualcomm
overlay|R|Capa de recursos: adapta el aspecto o la configuración de otra app
provider|R|Almacena y comparte datos del sistema
telephony|R|Telefonía y red móvil
.ims|R|Llamadas por 4G/5G y Wi-Fi
carrier|A|Funciones de tu operadora
bluetooth|R|Relacionado con Bluetooth
wifi|R|Relacionado con Wi-Fi
nfc|A|Relacionado con NFC
camera|A|Relacionado con la cámara
location|A|Relacionado con la ubicación
inputmethod|R|Teclado o entrada de texto
permission|R|Gestión de permisos
certinstaller|R|Instalación de certificados de seguridad
wallpaper|A|Fondos de pantalla
theme|A|Temas y personalización
fingerprint|R|Lector de huellas
biometric|R|Desbloqueo biométrico
print|A|Impresión
com.qualcomm|R|Componente de hardware de Qualcomm
com.qti|R|Componente de hardware de Qualcomm
vendor.|R|Componente del fabricante del hardware
com.motorola|A|Función o servicio de Motorola
com.lenovo|A|Servicio de Lenovo, propietaria de Motorola
com.google.android|A|Componente o app de Google
com.android|R|Componente básico de Android
com.facebook|A|App o servicio de Meta
""".trim().lines().map { it.split("|") }

private fun risk(level: String) = when (level) {
    "V" -> "🟢 Normalmente se puede desactivar"
    "A" -> "🟡 Puedes perder funciones"
    else -> "🔴 No desactivar"
}

fun describe(pkg: String, system: Boolean = true): String {
    known[pkg]?.let { return "${it.second}\n${risk(it.first)}" }
    if (!system) return "App instalada por ti\n🟢 Puedes desactivarla o desinstalarla"
    val rule = rules.firstOrNull { pkg.contains(it[0], true) }
        ?: return "Componente del sistema sin identificar\n🔴 No desactivar sin investigar"
    return "${rule[2]} (estimado por el nombre)\n${risk(rule[1])}"
}
