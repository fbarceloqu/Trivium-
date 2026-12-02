import com.controlparental.kioscosuave.KioskGuardRules
import com.controlparental.kioscosuave.KioskGuardRules.HealthStatus
import com.controlparental.kioscosuave.KioskGuardRules.Reason
import kotlin.system.exitProcess

/**
 * Guardián del kiosco: qué pantallas del sistema se bloquean y cuándo se
 * reporta el estado de las protecciones. Los textos imitan los de One UI
 * (Galaxy Tab A7) en español y los de Android en inglés.
 */
private var fallas = 0
private fun check(cond: Boolean, msg: String) {
    if (!cond) { println("  FALLA: $msg"); fallas++ }
}

fun main() {
    val R = KioskGuardRules
    val settings = "com.android.settings"

    println("### 1. Pantallas que sirven para desactivar el kiosco ###\n")
    val blocked = listOf(
        Triple(settings, listOf("Información de la aplicación", "Kiosco Suave", "Forzar detención", "Desinstalar"), Reason.APP),
        Triple(settings, listOf("Aplicaciones predeterminadas", "Aplicación de inicio", "Kiosco Suave"), Reason.APP),
        Triple("com.google.android.permissioncontroller", listOf("Aplicación de inicio", "One UI Home", "Kiosco Suave"), Reason.APP),
        Triple("com.samsung.accessibility", listOf("Aplicaciones instaladas", "Kiosco Suave", "Desactivado"), Reason.APP),
        Triple(settings, listOf("Apps de administración del dispositivo", "Kiosco Suave Admin"), Reason.APP),
        Triple("com.google.android.packageinstaller", listOf("Kiosco Suave", "¿Quieres desinstalar esta app?", "Cancelar", "Aceptar"), Reason.APP),
        Triple(settings, listOf("Fecha y hora", "Fecha y hora automáticas", "Establecer fecha"), Reason.DATE_TIME),
        Triple(settings, listOf("Date & time", "Automatic date and time"), Reason.DATE_TIME),
        Triple(settings, listOf("Buscar", "KIOSCO SUAVE"), Reason.APP),              // búsqueda en Ajustes
        Triple(settings, listOf("trivium"), Reason.APP),
        // Restablecer: devuelve la app de inicio a Samsung o apaga la accesibilidad.
        Triple(settings, listOf("¿Restablecer preferencias de aplicaciones?", "Se restablecerán todas las preferencias de:", "Restablecer"), Reason.RESET),
        Triple(settings, listOf("Restablecer todos los ajustes", "Se restablecerán todos los ajustes de la tablet"), Reason.RESET),
        Triple(settings, listOf("Restablecer valores de fábrica", "Se borrarán todos los datos"), Reason.RESET),
        Triple(settings, listOf("Reset app preferences?"), Reason.RESET)
    )
    blocked.forEach { (pkg, texts, expected) ->
        check(R.blockReason(pkg, texts) == expected, "no bloquea $pkg $texts (esperado $expected)")
    }

    println("### 2. El resto de Ajustes sigue libre ###\n")
    val allowed = listOf(
        settings to listOf("Ajustes", "Conexiones", "Sonidos y vibración", "Pantalla"),
        settings to listOf("Administración general", "Idioma", "Teclado", "Fecha y hora"),   // renglón, no la pantalla
        settings to listOf("Wi-Fi", "Casa", "Conectado"),
        settings to listOf("Detalles de USB", "Transferir archivos"),
        // El menú «Restablecer» y la sección donde aparece siguen libres.
        settings to listOf("Administración general", "Restablecer", "Actualización de software"),
        settings to listOf("Restablecer", "Restablecer ajustes de red", "Restablecer configuración de accesibilidad"),
        "com.samsung.accessibility" to listOf("Accesibilidad", "Mejoras de visibilidad", "Mejoras auditivas"),
        // Las apps normales nunca se bloquean, digan lo que digan.
        "com.google.android.youtube" to listOf("Kiosco Suave: cómo funciona"),
        "com.sec.android.app.launcher" to listOf("Kiosco Suave", "YouTube"),
        "com.android.systemui" to listOf("Kiosco Suave activo")                          // su notificación
    )
    allowed.forEach { (pkg, texts) ->
        check(R.blockReason(pkg, texts) == null, "bloquea por error $pkg $texts")
    }
    check(R.normalize("  Fecha y HORA   automáticas ") == "fecha y hora automaticas", "normalización")

    println("### 3. Estado de las protecciones ###\n")
    val ok = HealthStatus(isHome = true, accessibility = true, deviceAdmin = true, locked = true)
    check(ok.armed && ok.issues().isEmpty(), "todo activo debe estar armado y sin pendientes")
    // Lo que pasó tras la reinstalación del 10-nov.
    val reinstalled = HealthStatus(isHome = false, accessibility = false, deviceAdmin = false, locked = true)
    check(!reinstalled.armed && reinstalled.issues().size == 3, "tras reinstalar debe marcar las tres protecciones")
    check(!ok.copy(isHome = false).armed, "sin ser app de inicio no está armado")
    check(!ok.copy(accessibility = false).armed, "sin accesibilidad no está armado")
    check(ok.copy(deviceAdmin = false).armed, "sin administrador sigue armado (solo dificulta desinstalar)")

    println("### 4. Cuándo se reporta ###\n")
    val beat = KioskGuardRules.HEARTBEAT_MS
    check(R.shouldReport(null, ok, 0, 1), "el primer estado siempre se reporta")
    check(!R.shouldReport(ok, ok, 1_000, 1_000 + beat - 1), "sin cambios y antes del latido no se reporta")
    check(R.shouldReport(ok, ok, 1_000, 1_000 + beat), "al cumplirse el latido se reporta")
    check(R.shouldReport(ok, ok.copy(accessibility = false), 1_000, 1_001), "un cambio se reporta de inmediato")
    check(R.shouldReport(ok, ok.copy(locked = false), 1_000, 1_001), "desbloquear también se reporta")

    println("### 5. Órdenes del panel: una sola vez ###\n")
    run {
        val O = com.controlparental.kioscosuave.ParentOrders
        val today = "2026-12-01"
        val lock = O.key(today, "LOCK_TODAY", 1_000L)
        check(O.shouldApply(lock, today, today, null), "una orden nueva de hoy se aplica")
        // La niña termina los retos y vuelve al kiosco: la misma orden NO se repite.
        check(!O.shouldApply(lock, today, today, lock), "la misma orden no se vuelve a aplicar (rebloqueo del 1-dic)")
        val again = O.key(today, "LOCK_TODAY", 2_000L)
        check(O.shouldApply(again, today, today, lock), "un segundo «Bloquear ahora» del padre sí se aplica")
        check(!O.shouldApply(O.key("2026-11-30", "UNLOCK_TODAY", 5L), "2026-11-30", today, null), "una orden de otro día se ignora")
        check(O.key(today, "LOCK_TODAY", null) == null && !O.shouldApply(null, today, today, null), "sin hora del servidor todavía, se espera")
    }

    println(if (fallas == 0) "PASS: guardián del kiosco (pantallas bloqueadas, Ajustes libres, estado y latido)."
            else "\n$fallas FALLAS")
    if (fallas != 0) exitProcess(1)
}
