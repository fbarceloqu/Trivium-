package com.controlparental.kioscosuave

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.controlparental.kioscosuave.KioskGuardRules.HealthStatus

/**
 * Revisa si el kiosco está ARMADO y se lo reporta al padre.
 *
 * El 10-nov se reinstaló la app: Android quitó a Trivium como app de inicio y
 * apagó su servicio de accesibilidad, y el kiosco estuvo 20 días sin retener la
 * tablet sin que nadie lo notara. Con esto, el panel lo marca en rojo el mismo
 * día; y si la tablet deja de reportar (apagada, modo seguro, desinstalada), el
 * panel lo ve porque falta la señal.
 */
object KioskHealth {
    private const val TAG = "KioscoHealth"

    @Volatile private var lastReported: HealthStatus? = null
    @Volatile private var lastReportAt = 0L

    fun isHome(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = ctx.getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)) return roles.isRoleHeld(RoleManager.ROLE_HOME)
        }
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = ctx.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        return resolved?.activityInfo?.packageName == ctx.packageName
    }

    fun accessibilityOn(ctx: Context): Boolean {
        val cr = ctx.contentResolver
        if (Settings.Secure.getInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1) return false
        val enabled = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(ctx, KioskAccessibilityService::class.java)
        return enabled.split(':').any { entry ->
            ComponentName.unflattenFromString(entry.trim()) == me
        }
    }

    fun check(ctx: Context): HealthStatus = HealthStatus(
        isHome = isHome(ctx),
        accessibility = accessibilityOn(ctx),
        deviceAdmin = KioskDeviceAdminReceiver.isActive(ctx),
        locked = SessionStateMachine.isLocked(ctx)
    )

    /**
     * Reporta el estado si cambió o si toca el latido; con [force], siempre.
     * Nunca lanza: una falla aquí no debe afectar al kiosco.
     */
    fun report(ctx: Context, force: Boolean = false) {
        if (!ProfileStore.isConfigured(ctx)) return
        try {
            val status = check(ctx)
            val now = System.currentTimeMillis()
            if (!force && !KioskGuardRules.shouldReport(lastReported, status, lastReportAt, now)) return
            lastReported = status
            lastReportAt = now
            if (!status.armed) Log.w(TAG, "Kiosco DESARMADO: ${status.issues()}")
            // Primero se (re)liga la tablet a su perfil: las reglas solo dejan
            // escribir el día a la tablet ligada (deviceUid). Antes esto solo
            // pasaba al abrirse el kiosco en pantalla, y una tablet recién
            // reinstalada no reportaba nada hasta que alguien la desbloqueara.
            // Firestore aplica las escrituras de un cliente en orden.
            ProgressSync.registerChild(ctx)
            ProgressSync.reportHealth(ctx, status)
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo revisar el estado: ${e.message}")
        }
    }
}
