package com.controlparental.kioscosuave

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Rearranca el servicio en primer plano tras reiniciar la tablet o tras
 * ACTUALIZAR la app. Al ser el HOME, el kiosco vuelve a mostrarse solo, pero el
 * servicio (y con él el latido que ve el panel) no arrancaba hasta que alguien
 * desbloqueara la tablet: tras instalar una versión nueva, el panel podía
 * pasar horas sin señal.
 *
 * Ambas difusiones están exentas de la restricción de Android 12+ para iniciar
 * servicios en primer plano desde segundo plano.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            Log.d("KioscoBoot", "$action: iniciando servicio del kiosco.")
            if (ProfileStore.isConfigured(context)) {
                try {
                    KioskForegroundService.start(context)
                } catch (e: Exception) {
                    // Si el sistema lo impide, se arranca al mostrarse el kiosco.
                    Log.w("KioscoBoot", "No se pudo iniciar el servicio: ${e.message}")
                }
                KioskHealth.report(context, force = true)
            }
        }
    }
}
