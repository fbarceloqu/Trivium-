package com.controlparental.kioscosuave

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Fase A de la nube: sube el progreso de la tablet a Firestore.
 *
 * Modelo de datos (una tablet = un niño):
 *   children/{androidId}
 *       name, grade, lastSeen, updatedAt
 *   children/{androidId}/days/{yyyy-MM-dd}
 *       math:    { correct, attempts }
 *       english: { correct, attempts }
 *       reading: { score, attempts }
 *       unlockedAt, evasions: { count, lastPackage, lastAt }
 *
 * Todo es best-effort y fire-and-forget: si no hay internet, el SDK de
 * Firestore guarda en disco y sincroniza solo cuando vuelva la conexión.
 * El kiosco NUNCA depende de la nube para funcionar (sigue 100% offline).
 */
object ProgressSync {

    private const val TAG = "TriviumSync"
    private val db get() = FirebaseFirestore.getInstance()
    private var lastEvasionReportAt = 0L
    private var parentControlListener: ListenerRegistration? = null

    @SuppressLint("HardwareIds")
    fun childId(ctx: Context): String = ProfileStore.cloudChildId(ctx)
        ?: (Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown")

    private fun today(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun childDoc(ctx: Context) = db.collection("children").document(childId(ctx))
    private fun dayDoc(ctx: Context) = childDoc(ctx).collection("days").document(today())

    /** Escucha órdenes del padre sin que el niño tenga que reiniciar la app. */
    fun startParentControlListener(ctx: Context, onAction: (unlock: Boolean) -> Unit) {
        parentControlListener?.remove()
        val attach = {
            parentControlListener = childDoc(ctx).addSnapshotListener { snap, error ->
                if (error != null || snap == null || !snap.exists()) return@addSnapshotListener
                val control = snap.get("parentOverride") as? Map<*, *> ?: return@addSnapshotListener
                val date = control["date"] as? String
                val action = control["action"] as? String
                val at = (control["requestedAt"] as? com.google.firebase.Timestamp)?.toDate()?.time
                // Cada orden se aplica una sola vez (ver ParentOrders): antes un
                // «Bloquear ahora» volvía a bloquear cada vez que se regresaba al
                // kiosco, aunque la niña ya hubiera terminado los retos.
                val key = ParentOrders.key(date, action, at)
                if (!ParentOrders.shouldApply(key, date, today(), SessionStateMachine.lastParentOrder(ctx))) return@addSnapshotListener
                SessionStateMachine.markParentOrderApplied(ctx, key!!)
                when (action) {
                    "UNLOCK_TODAY" -> onAction(true)
                    "LOCK_TODAY" -> onAction(false)
                }
            }
        }
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser != null) attach()
        else auth.signInAnonymously().addOnSuccessListener { attach() }
    }

    fun stopParentControlListener() {
        parentControlListener?.remove()
        parentControlListener = null
    }

    /** Ejecuta [block] con sesión anónima de Firebase garantizada. */
    private fun withAuth(block: () -> Unit) {
        val auth = FirebaseAuth.getInstance()
        if (auth.currentUser != null) {
            block()
            return
        }
        auth.signInAnonymously()
            .addOnSuccessListener { block() }
            .addOnFailureListener { Log.w(TAG, "Auth anónima falló (¿proveedor deshabilitado?): ${it.message}") }
    }

    /**
     * Registra/actualiza el perfil del niño y marca actividad (llamar al abrir
     * la app). Incluye el verificador con sal del PIN y ajustes: si se borran los
     * datos locales o se reinstala, tryRestoreProfile los recupera.
     */
    fun registerChild(ctx: Context) {
        if (!ProfileStore.isConfigured(ctx)) return
        val profile = ProfileStore.getProfile(ctx)
        withAuth {
            val data = mutableMapOf<String, Any>(
                "name" to profile.name,
                "grade" to profile.grade.name,
                "deviceUid" to (FirebaseAuth.getInstance().currentUser?.uid ?: ""),
                "blockSettings" to ProfileStore.blockSettings(ctx),
                "emergencyCalls" to ProfileStore.emergencyCalls(ctx),
                "lastSeen" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            // El PIN solo se toca cuando ya existe el verificador PBKDF2. Una
            // tablet que se actualizó pero cuyo padre aún no escribe el PIN
            // sigue con el hash viejo en local: si aquí se borrara pinHash, la
            // nube se quedaría sin respaldo y un borrado de datos dejaría la
            // configuración abierta para que el niño pusiera su propio PIN.
            val verifier = ProfileStore.pinVerifier(ctx)
            val salt = ProfileStore.pinSalt(ctx)
            if (!verifier.isNullOrBlank() && !salt.isNullOrBlank()) {
                data["pinVerifier"] = verifier
                data["pinSalt"] = salt
                // Migrado: el hash SHA-256 heredado ya no se vuelve a subir.
                data["pinHash"] = FieldValue.delete()
            }
            childDoc(ctx).set(data, SetOptions.merge())
                .addOnFailureListener { Log.w(TAG, "registerChild: ${it.message}") }
        }
    }

    /**
     * Intenta restaurar el perfil (nombre, nivel, PIN, ajustes) y la sesión de
     * hoy desde Firestore. Llama a [onResult] con true si restauró algo.
     * Best-effort: si no hay internet o no hay respaldo, onResult(false).
     */
    fun tryRestoreProfile(ctx: Context, onResult: (Boolean) -> Unit) {
        val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
        val run = {
            childDoc(ctx).get()
                .addOnSuccessListener { snap ->
                    val pinVerifier = snap.getString("pinVerifier")
                    val pinSalt = snap.getString("pinSalt")
                    val legacyPinHash = snap.getString("pinHash")
                    if (snap.exists() && (!pinVerifier.isNullOrBlank() || !legacyPinHash.isNullOrBlank())) {
                        ProfileStore.restoreFromCloud(
                            ctx,
                            name = snap.getString("name") ?: "Estudiante",
                            gradeName = snap.getString("grade"),
                            pinVerifier = pinVerifier,
                            pinSalt = pinSalt,
                            legacyPinHash = legacyPinHash,
                            blockSettings = snap.getBoolean("blockSettings") ?: true,
                            emergencyCalls = snap.getBoolean("emergencyCalls") ?: true
                        )
                        // Restaurar también la sesión del día (si hoy ya desbloqueó).
                        dayDoc(ctx).get()
                            .addOnSuccessListener { day ->
                                if (day.exists() && day.get("unlockedAt") != null) {
                                    SessionStateMachine.setUnlocked(ctx)
                                }
                                onResult(true)
                            }
                            .addOnFailureListener { onResult(true) }
                    } else {
                        onResult(false)
                    }
                }
                .addOnFailureListener {
                    Log.w(TAG, "tryRestoreProfile: ${it.message}")
                    onResult(false)
                }
        }
        if (auth.currentUser != null) run()
        else auth.signInAnonymously()
            .addOnSuccessListener { run() }
            .addOnFailureListener { onResult(false) }
    }

    /** Resultado de una etapa de opción múltiple ("math" o "english"). */
    fun reportStage(ctx: Context, stage: String, correct: Int, attempts: Int) {
        withAuth {
            dayDoc(ctx).set(
                mapOf(
                    stage to mapOf("correct" to correct, "attempts" to attempts),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).addOnFailureListener { Log.w(TAG, "reportStage($stage): ${it.message}") }
        }
    }

    /**
     * Observa el refuerzo de ortografía activo desde las guías del padre.
     * La red nunca bloquea el reto: ante cualquier fallo se conserva la última
     * instrucción guardada localmente.
     */
    fun observeEnglishFocus(ctx: Context, onResult: (EnglishFocus?) -> Unit): () -> Unit {
        var registration: ListenerRegistration? = null
        var closed = false
        withAuth {
            if (closed) return@withAuth
            registration = childDoc(ctx).collection("guides")
                .addSnapshotListener(MetadataChanges.INCLUDE) { docs, error ->
                    if (closed) return@addSnapshotListener
                    if (error != null) {
                        Log.w(TAG, "observeEnglishFocus: ${error.message}")
                        return@addSnapshotListener
                    }
                    if (docs == null || docs.metadata.isFromCache) return@addSnapshotListener
                    val focus = docs.documents.asSequence()
                        .filter { it.getString("subject") == "ENGLISH" }
                        .filter { it.getBoolean("paused") != true }
                        .mapNotNull { doc ->
                            val target = (doc.getLong("correctTarget") ?: 30L).toInt()
                            val weeklyWords = doc.get("spellingWords")
                                ?.let { it as? List<*> }
                                ?.filterIsInstance<String>()
                                .orEmpty()
                            // Una lista explícita del panel siempre tiene
                            // prioridad sobre el antiguo formato "Spelling B".
                            EnglishFocusStore.withWords(weeklyWords, target)?.let { return@mapNotNull it }
                            val text = buildList {
                                add(doc.getString("title") ?: "")
                                doc.get("topics")
                                    ?.let { it as? List<*> }
                                    ?.filterIsInstance<String>()
                                    ?.forEach(::add)
                            }
                            EnglishFocusStore.detect(
                                text,
                                target
                            )
                        }
                        .firstOrNull()
                    EnglishFocusStore.save(ctx, focus)
                    onResult(focus)
                }
        }
        return {
            closed = true
            registration?.remove()
        }
    }

    /** Resultado de la comprensión lectora (score 0-100, nº de envíos). */
    fun reportReading(ctx: Context, score: Int, attempts: Int) {
        withAuth {
            dayDoc(ctx).set(
                mapOf(
                    "reading" to mapOf("score" to score, "attempts" to attempts),
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).addOnFailureListener { Log.w(TAG, "reportReading: ${it.message}") }
        }
    }

    /** Guarda el resumen de una sesión para que el padre vea qué contestó. */
    fun reportSession(ctx: Context, stage: String, attempts: List<StageAttempt>) {
        if (attempts.isEmpty()) return
        val correct = attempts.count { it.correct }
        withAuth {
            dayDoc(ctx).collection("sessions").document("${System.currentTimeMillis()}_$stage").set(
                mapOf(
                    "stage" to stage,
                    "correct" to correct,
                    "attempts" to attempts.size,
                    "accuracy" to correct.toFloat() / attempts.size,
                    "completedAt" to FieldValue.serverTimestamp(),
                    "exercises" to attempts.map { a -> mapOf(
                        "question" to a.question.take(500),
                        "selected" to a.selected.take(200),
                        "answer" to a.answer.take(200),
                        "correct" to a.correct,
                        "explanation" to a.explanation.take(500)
                    )
                    }
                )
            ).addOnFailureListener { Log.w(TAG, "reportSession($stage): ${it.message}") }
        }
    }

    /**
     * Sube el estado de UNA habilidad a `children/{id}/skills/{skillId}`.
     *
     * Es lo que permitirá al panel de padres mostrar el mapa de dominio ("qué
     * domina, qué le cuesta") en vez del `7/10` de hoy, que no dice nada sobre
     * QUÉ necesita practicar.
     *
     * Best-effort como el resto: si no hay red, el SDK de Firestore lo guarda
     * en disco y lo sincroniza después. La memoria local nunca depende de esto.
     */
    fun reportSkill(ctx: Context, skillId: String, state: com.controlparental.kioscosuave.curriculum.SkillState?) {
        if (state == null) return
        withAuth {
            childDoc(ctx).collection("skills").document(skillId).set(
                mapOf(
                    "practices" to state.practices,
                    "correct" to state.correct,
                    "streak" to state.streak,
                    "lapses" to state.lapses,
                    "accuracy" to state.accuracy,
                    "mastery" to state.mastery.name,
                    "intervalDays" to state.intervalDays,
                    "lastPracticedAt" to state.lastPracticedAt,
                    "dueAt" to state.dueAt,
                    "recentErrors" to state.recentErrors,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).addOnFailureListener { Log.w(TAG, "reportSkill($skillId): ${it.message}") }
        }
    }

    /** El niño completó todo y la tablet quedó libre. */
    fun reportUnlocked(ctx: Context) {
        withAuth {
            dayDoc(ctx).set(
                mapOf("unlockedAt" to FieldValue.serverTimestamp()),
                SetOptions.merge()
            ).addOnFailureListener { Log.w(TAG, "reportUnlocked: ${it.message}") }
        }
    }

    /**
     * Avance EN CURSO de una etapa (cada pocas respuestas), en `days/{hoy}.progress`.
     * `reportStage` solo se envía al aprobar; con esto el panel ve cuando el niño
     * lleva muchas respuestas sin lograrlo.
     */
    fun reportStageProgress(ctx: Context, stage: String, correct: Int, attempts: Int, recentHits: Int, window: Int) {
        withAuth {
            dayDoc(ctx).set(
                mapOf(
                    "progress" to mapOf(
                        stage to mapOf(
                            "correct" to correct,
                            "attempts" to attempts,
                            "recentHits" to recentHits,
                            "window" to window,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                ),
                SetOptions.merge()
            ).addOnFailureListener { Log.w(TAG, "reportStageProgress($stage): ${it.message}") }
        }
    }

    /**
     * Estado de las protecciones del kiosco, en el documento del DÍA.
     *
     * Va en `days/{hoy}` y no en la raíz del perfil a propósito: las reglas de
     * Firestore ya permiten a la tablet escribir ahí, así que no hace falta
     * desplegar reglas nuevas. Que falte `health` en el día de hoy es también
     * una señal: la tablet no ha reportado (apagada, modo seguro o sin Trivium).
     */
    fun reportHealth(ctx: Context, status: KioskGuardRules.HealthStatus) {
        withAuth {
            dayDoc(ctx).set(
                mapOf(
                    "health" to mapOf(
                        "armed" to status.armed,
                        "isHome" to status.isHome,
                        "accessibility" to status.accessibility,
                        "deviceAdmin" to status.deviceAdmin,
                        "locked" to status.locked,
                        "issues" to status.issues(),
                        "checkedAt" to FieldValue.serverTimestamp()
                    )
                ),
                SetOptions.merge()
            ).addOnFailureListener { Log.w(TAG, "reportHealth: ${it.message}") }
        }
    }

    /**
     * Intento de salir del kiosco interceptado por el Watchdog.
     * Con acelerador de 10s para no inundar Firestore con la ráfaga de rebotes.
     */
    fun reportEvasion(ctx: Context, packageName: String) {
        val now = System.currentTimeMillis()
        if (now - lastEvasionReportAt < 10_000) return
        lastEvasionReportAt = now
        withAuth {
            dayDoc(ctx).set(
                mapOf(
                    "evasions" to mapOf(
                        "count" to FieldValue.increment(1),
                        "lastPackage" to packageName,
                        "lastAt" to FieldValue.serverTimestamp()
                    )
                ),
                SetOptions.merge()
            ).addOnFailureListener { Log.w(TAG, "reportEvasion: ${it.message}") }
        }
    }
}
