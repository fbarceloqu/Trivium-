package com.controlparental.kioscosuave

import java.text.Normalizer
import java.util.Locale

/**
 * REGLAS DEL GUARDIÁN DEL KIOSCO
 * ==============================
 *
 * Kotlin puro (sin Android) para poder probarlas en tools/harness.
 *
 * Por qué existe: el kiosco solo vigilaba mientras el día estaba bloqueado. Un
 * día desbloqueado, Ajustes quedaba libre y bastaba cambiar la app de inicio o
 * apagar el servicio de accesibilidad para que al día siguiente no apareciera.
 * Y si se desarmaba (como tras la reinstalación del 10-nov), nadie se enteraba.
 *
 * Dos piezas:
 *  1. [blockReason]: qué pantallas de Ajustes sirven para desactivar el kiosco.
 *     Se bloquean SIEMPRE, también con el día desbloqueado. El resto de
 *     Ajustes sigue libre.
 *  2. [HealthStatus]: si el kiosco está armado, para avisar al padre.
 */
object KioskGuardRules {

    /** Apps del sistema desde las que se puede desactivar el kiosco. */
    val GUARDED_PACKAGES = setOf(
        "com.android.settings",
        "com.samsung.accessibility",
        "com.google.android.permissioncontroller",   // elegir app de inicio (Android 10+)
        "com.android.permissioncontroller",
        "com.google.android.packageinstaller",       // diálogo de desinstalar
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller"
    )

    /** Nombres con los que el sistema muestra a Trivium (app, servicio y administrador). */
    val APP_LABELS = listOf("Kiosco Suave", "Trivium")

    /**
     * Textos que solo aparecen DENTRO de la pantalla de fecha y hora. No se usa
     * el título «Fecha y hora» porque también es un renglón de «Administración
     * general», y bloquearíamos toda esa sección.
     */
    private val DATE_TIME_MARKERS = listOf(
        "fecha y hora automaticas", "fecha y hora automatica",
        "automatic date and time", "set date", "establecer fecha"
    )

    /**
     * Restablecer: «preferencias de aplicaciones» devuelve la app de inicio a la
     * de Samsung; «todos los ajustes» puede apagar la accesibilidad; «valores de
     * fábrica» borra la tablet. Son los títulos de los diálogos y pantallas de
     * confirmación, no el renglón «Restablecer» del menú.
     */
    private val RESET_MARKERS = listOf(
        "restablecer preferencias de aplicaciones", "restablecer las preferencias de aplicaciones",
        "reset app preferences",
        "restablecer todos los ajustes", "reset all settings",
        "restablecer valores de fabrica", "restablecer datos de fabrica", "factory data reset"
    )

    enum class Reason(val code: String, val label: String) {
        /** Cualquier pantalla del sistema que muestre a Trivium: info de la app
         *  (forzar detención, desinstalar), su servicio de accesibilidad, su
         *  administrador, la elección de app de inicio o el diálogo de desinstalar. */
        APP("app", "ajustes de Trivium"),
        /** Cambiar la fecha a un día ya desbloqueado engaña al kiosco. */
        DATE_TIME("fecha", "fecha y hora"),
        /** Restablecer preferencias, ajustes o valores de fábrica. */
        RESET("restablecer", "restablecer")
    }

    fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    /**
     * Si la ventana visible de [packageName] permite desactivar el kiosco.
     * [texts] son los textos y descripciones que muestra la ventana.
     */
    fun blockReason(packageName: String, texts: List<String>): Reason? {
        if (packageName !in GUARDED_PACKAGES) return null
        val shown = texts.map(::normalize).filter { it.isNotEmpty() }
        val labels = APP_LABELS.map(::normalize)
        if (shown.any { t -> labels.any { it in t } }) return Reason.APP
        if (packageName == "com.android.settings" && shown.any { t -> DATE_TIME_MARKERS.any { it in t } })
            return Reason.DATE_TIME
        if (packageName == "com.android.settings" && shown.any { t -> RESET_MARKERS.any { it in t } })
            return Reason.RESET
        return null
    }

    // =================================================================
    //  ESTADO DE LAS PROTECCIONES
    // =================================================================

    data class HealthStatus(
        val isHome: Boolean,
        val accessibility: Boolean,
        val deviceAdmin: Boolean,
        val locked: Boolean
    ) {
        /** Sin estas dos, el kiosco no retiene la tablet. */
        val armed: Boolean get() = isHome && accessibility

        fun issues(): List<String> = buildList {
            if (!isHome) add("Trivium no es la app de inicio")
            if (!accessibility) add("El servicio de accesibilidad está apagado")
            if (!deviceAdmin) add("El administrador de dispositivo está desactivado")
        }
    }

    /** Cada cuánto se confirma el estado aunque no cambie (latido). */
    const val HEARTBEAT_MS = 15 * 60 * 1000L

    /** Se reporta si algo cambió o si toca el latido. */
    fun shouldReport(previous: HealthStatus?, current: HealthStatus, lastReportAt: Long, now: Long): Boolean =
        previous != current || now - lastReportAt >= HEARTBEAT_MS
}

/**
 * ÓRDENES DEL PANEL («Desbloquear hoy», «Bloquear ahora»)
 *
 * Cada orden se aplica UNA sola vez. Antes la tablet la volvía a aplicar cada
 * vez que regresaba al kiosco durante todo el día: con un «Bloquear ahora» de
 * la mañana, la niña terminaba los retos, salía a otra app y al volver quedaba
 * bloqueada otra vez (1-dic-2026). Ahora, completar los retos después de la
 * orden gana, y el bloqueo solo sirve para reactivar las tareas una vez.
 */
object ParentOrders {
    /** Identidad de una orden; null si aún no tiene hora del servidor. */
    fun key(date: String?, action: String?, requestedAtMillis: Long?): String? =
        if (date == null || action == null || requestedAtMillis == null) null
        else "$date|$action|$requestedAtMillis"

    /** Se aplica solo si es de hoy y no se había aplicado ya. */
    fun shouldApply(key: String?, date: String?, today: String, lastApplied: String?): Boolean =
        key != null && date == today && key != lastApplied
}

