package com.controlparental.kioscosuave

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ciclo de vida del bloqueo diario. Bloqueado (LOCKED) hasta que el menor
 * completa los retos del día; se desbloquea por el resto de la jornada.
 *
 * LIMITACIÓN CONOCIDA (v1): usa la fecha LOCAL del dispositivo, por lo que el
 * menor podría cambiar la hora para "saltar" el día. En v2 (con Firestore) se
 * validará contra serverTimestamp. Ver memoria trivium-pendientes.
 */
object SessionStateMachine {

    private const val PREFS = "KioscoStatePrefs"
    private const val KEY_LAST_UNLOCKED_DATE = "last_unlocked_date"

    fun today(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    fun isLocked(ctx: Context): Boolean {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LAST_UNLOCKED_DATE, "") != today()
    }

    fun setUnlocked(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_UNLOCKED_DATE, today())
            .apply()
    }

    private const val KEY_LAST_ORDER = "last_parent_order"
    private const val KEY_STAGE = "stage_of_day"

    /**
     * Etapa del reto en la que va el niño HOY (MATH, ENGLISH, READING). Antes
     * vivía solo en memoria: cualquier reinicio de la app (una actualización,
     * Android cerrándola para liberar memoria) lo regresaba a Mate aunque ya la
     * hubiera aprobado.
     */
    fun savedStage(ctx: Context): String? {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STAGE, null) ?: return null
        val (date, stage) = raw.split('|').let { if (it.size == 2) it[0] to it[1] else return null }
        return stage.takeIf { date == today() }
    }

    fun saveStage(ctx: Context, stage: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_STAGE, "${today()}|$stage").apply()
    }

    /** Última orden del panel ya aplicada (ver [ParentOrders]). */
    fun lastParentOrder(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_LAST_ORDER, null)

    fun markParentOrderApplied(ctx: Context, key: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_LAST_ORDER, key).apply()
    }

    /** Re-bloquea (fin de sesión / downtime iniciado por el padre). */
    fun setLocked(ctx: Context) {
        // «Bloquear ahora» reactiva las tareas desde el principio.
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_UNLOCKED_DATE)
            .remove(KEY_STAGE)
            .apply()
        StageProgressStore.clearDay(ctx, today())
    }
}
