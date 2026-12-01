package com.controlparental.kioscosuave

/**
 * Nivel escolar del menor. Determina automáticamente la dificultad y las metas
 * de los retos (decisión: "dificultad automática por nivel escolar").
 *
 * El nombre interno PREESCOLAR se conserva aunque se muestre como "1º de
 * primaria": es el valor guardado en la tablet y en Firestore, y si se
 * renombrara, [fromName] no lo reconocería y el perfil existente caería en
 * PRIMARIA sin avisar. Lo que ve el usuario es [label].
 */
enum class GradeLevel(val label: String) {
    PREESCOLAR("1º de primaria"),
    PRIMARIA("Primaria (2º a 6º)"),
    SECUNDARIA("Secundaria");

    companion object {
        fun fromName(name: String?): GradeLevel =
            entries.firstOrNull { it.name == name } ?: PRIMARIA
    }
}

/** STARTER = recién sale de preescolar: contar objetos, vocabulario con dibujos. */
enum class Difficulty { STARTER, EASY, MEDIUM, HARD }

/**
 * Configuración de retos derivada del nivel escolar.
 * Mapeo v1: Primaria -> fácil y pocas repeticiones; Secundaria -> difícil.
 * Un mismo dispositivo = un solo niño (una tablet por niño).
 */
/**
 * Cada etapa se aprueba con PRECISIÓN >= 80% medida sobre una VENTANA MÓVIL de
 * las últimas N respuestas (no sobre todo el historial). Así el niño puede
 * remontar respondiendo bien, pero quien adivina al azar nunca llega al 80%.
 * Una sola oportunidad por pregunta: fallar cuenta dentro de la ventana.
 */
data class ChallengeConfig(
    val difficulty: Difficulty,
    val mathWindow: Int,    // ventana de las últimas N respuestas de mate
    val englishWindow: Int, // ventana de las últimas N respuestas de inglés
    /** Respuestas mínimas de Mate en el día, aunque la ventana ya esté al 80%. */
    val mathMinAnswers: Int = mathWindow
)

data class ChildProfile(
    val name: String,
    val grade: GradeLevel
) {
    val config: ChallengeConfig
        get() = when (grade) {
            // Mate e Inglés se duplicaron (decisión del padre, 30-nov-2026).
            //
            // Mate (decisión del padre, 1-dic-2026): se aprueba con 8 de las
            // ÚLTIMAS 10 y al menos 20 respuestas en el día. Con 16 de 20, una
            // alumna con ~43 % de acierto aprobaba el 5 % de los días; con
            // 8 de 10, el 76 %. Se conserva el doble de práctica (mínimo 20).
            //
            // Inglés sigue con 16 de las últimas 20. La lectura no cambia.
            GradeLevel.PREESCOLAR -> ChallengeConfig(
                difficulty = Difficulty.STARTER,
                mathWindow = 10,      // 8 de las últimas 10 (80%)
                englishWindow = 20,
                mathMinAnswers = 20
            )
            GradeLevel.PRIMARIA -> ChallengeConfig(
                difficulty = Difficulty.EASY,
                // Si falla, la ventana móvil le permite remontar.
                mathWindow = 10,
                englishWindow = 20,
                mathMinAnswers = 20
            )
            GradeLevel.SECUNDARIA -> ChallengeConfig(
                difficulty = Difficulty.HARD,
                mathWindow = 10,      // 8 de las últimas 10 (80%)
                englishWindow = 10,   // antes 5
                mathMinAnswers = 20
            )
        }
}
