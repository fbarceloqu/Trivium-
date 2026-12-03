package com.controlparental.kioscosuave

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager

/**
 * Watchdog (modo suave). Dos trabajos:
 *
 *  1. GUARDIÁN (siempre, también con el día desbloqueado): saca al menor de las
 *     pantallas de Ajustes que sirven para desactivar el kiosco. Ver
 *     [KioskGuardRules.blockReason].
 *  2. REBOTE (solo con el día bloqueado): si abre otra app, lo regresa al kiosco.
 *
 * Es REACTIVO, no una barrera infranqueable: el modo seguro lo evade. Por eso
 * además se reporta el estado de las protecciones al panel ([KioskHealth]).
 *
 * El padre, tras escribir su PIN, tiene unos minutos de mantenimiento en los que
 * el watchdog no actúa ([ProfileStore.inMaintenance]).
 */
class KioskAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "KioscoWatchdog"
        var isServiceConnected = false
            private set

        private val EMERGENCY_PACKAGES = setOf(
            "com.android.phone",
            "com.android.server.telecom",
            "com.google.android.dialer",
            "com.android.dialer"
        )
        private const val SETTINGS_PACKAGE = "com.android.settings"

        // Ventanas del sistema que NO deben provocar rebote: la barra/panel del
        // sistema y los teclados (si rebotáramos al abrir el teclado, el niño no
        // podría escribir su resumen dentro del propio kiosco).
        private val SYSTEM_UI_PACKAGES = setOf(
            "com.android.systemui"
        )

        /** Tope de nodos al leer una ventana: Ajustes nunca necesita más. */
        private const val MAX_NODES = 400
        /** Ajustes emite muchos cambios de contenido: se revisa como mucho cada 0.6 s. */
        private const val GUARD_THROTTLE_MS = 600L
    }

    /** Paquetes de los teclados (IME) instalados; se calculan al conectar. */
    private var imePackages: Set<String> = emptySet()
    private var lastGuardCheck = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceConnected = true
        imePackages = keyboardPackages()
        Log.d(TAG, "Watchdog conectado. Teclados excluidos: $imePackages")
        KioskHealth.report(applicationContext, force = true)
        // Tras una actualización (o al reactivar el servicio) puede haber otra
        // pantalla al frente: Android muestra el escritorio de Samsung mientras
        // se reinstala el kiosco y ahí se queda, sin un cambio de ventana que
        // dispare el rebote. Con el día bloqueado, se trae el kiosco de vuelta.
        val ctx = applicationContext
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (ProfileStore.isConfigured(ctx) && SessionStateMachine.isLocked(ctx) && power.isInteractive) {
            bounceToLauncher(ctx)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return
        val packageName = event.packageName?.toString() ?: return
        val ctx = applicationContext
        if (packageName == ctx.packageName) return
        if (ProfileStore.inMaintenance(ctx)) return

        // Con la pantalla apagada nadie está "saliendo" del kiosco. Al apagarse,
        // One UI emite un cambio de ventana de su launcher; rebotar ahí inyecta
        // HOME, que despierta la pantalla y la deja en un ciclo de encendido.
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (!power.isInteractive) return

        // 1) GUARDIÁN: también con el día desbloqueado.
        if (ProfileStore.blockSettings(ctx) && packageName in KioskGuardRules.GUARDED_PACKAGES) {
            val now = SystemClock.uptimeMillis()
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || now - lastGuardCheck >= GUARD_THROTTLE_MS) {
                lastGuardCheck = now
                val reason = KioskGuardRules.blockReason(packageName, visibleTexts())
                if (reason != null) {
                    Log.w(TAG, "Pantalla protegida (${reason.label}) en $packageName: se cierra.")
                    ProgressSync.reportEvasion(ctx, "ajustes:${reason.code}")
                    // Atrás cierra un diálogo (desinstalar, elegir app de inicio);
                    // luego se vuelve al kiosco.
                    performGlobalAction(GLOBAL_ACTION_BACK)
                    bounceToLauncher(ctx)
                    return
                }
            }
        }

        // 2) REBOTE: solo cambios de ventana y solo con el día bloqueado.
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!SessionStateMachine.isLocked(ctx)) return

        // Ignorar ventanas del sistema y teclados: no son "salidas" del kiosco.
        if (packageName in SYSTEM_UI_PACKAGES || packageName in imePackages) return

        // Permitir llamadas de emergencia si el padre lo habilitó.
        if (ProfileStore.emergencyCalls(ctx) && packageName in EMERGENCY_PACKAGES) {
            Log.i(TAG, "Excepción de emergencia: $packageName permitido.")
            return
        }

        // Bloquear Ajustes explícitamente si está configurado (evita apagar el kiosco).
        if (ProfileStore.blockSettings(ctx) && packageName == SETTINGS_PACKAGE) {
            Log.w(TAG, "Intento de abrir Ajustes bloqueado.")
            ProgressSync.reportEvasion(ctx, packageName)
            bounceToLauncher(ctx)
            return
        }

        Log.w(TAG, "Desafíos incompletos. Rebotando desde $packageName al kiosco.")
        ProgressSync.reportEvasion(ctx, packageName)
        bounceToLauncher(ctx)
    }

    /**
     * Teclados que no deben provocar rebote.
     *
     * Antes se exentaba a TODA app que trajera un teclado instalado, activado o
     * no. Snapchat trae uno, así que en una de las tablets el watchdog nunca la
     * regresaba si abría Snapchat. Ahora solo cuentan los teclados ACTIVADOS y
     * que no son una app que se abra desde el menú (un teclado de verdad no
     * tiene ícono; Snapchat sí).
     */
    private fun keyboardPackages(): Set<String> {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return imm.enabledInputMethodList.map { it.packageName }.filter { pkg ->
            launcher.setPackage(pkg)
            packageManager.queryIntentActivities(launcher, PackageManager.MATCH_DEFAULT_ONLY).isEmpty()
        }.toSet()
    }

    /** Textos y descripciones de la ventana activa (para reconocer la pantalla). */
    private fun visibleTexts(): List<String> {
        val root = rootInActiveWindow ?: return emptyList()
        val out = ArrayList<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var seen = 0
        while (queue.isNotEmpty() && seen < MAX_NODES) {
            val node = queue.removeFirst()
            seen++
            node.text?.let { out += it.toString() }
            node.contentDescription?.let { out += it.toString() }
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return out
    }

    private fun bounceToLauncher(context: Context) {
        // Si Trivium es la app de inicio, ir a HOME es lo más fiable: siempre
        // está permitido para un servicio de accesibilidad.
        //
        // Si NO lo es (se reinstaló, o alguien eligió otra app de inicio), HOME
        // lleva al escritorio de Samsung, que a su vez provoca otro rebote: la
        // tablet quedaba parpadeando entre los dos. En ese caso se abre el
        // kiosco directamente, que un servicio de accesibilidad activo sí puede
        // hacer desde segundo plano, y se avisa al panel.
        val home = KioskHealth.isHome(context)
        if (home) performGlobalAction(GLOBAL_ACTION_HOME)
        else KioskHealth.report(context)

        try {
            val intent = Intent(context, LauncherActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "startActivity falló: ${e.message}")
            if (!home) performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    override fun onInterrupt() {
        Log.e(TAG, "Watchdog interrumpido por el sistema.")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        // Se está apagando el servicio: avisar mientras el proceso sigue vivo.
        isServiceConnected = false
        KioskHealth.report(applicationContext, force = true)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceConnected = false
        Log.d(TAG, "Watchdog apagado.")
    }
}
