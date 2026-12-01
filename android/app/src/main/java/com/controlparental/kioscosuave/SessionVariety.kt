package com.controlparental.kioscosuave

/**
 * Variedad dentro de una sesión.
 *
 * Antes, al pedir la siguiente pregunta solo se evitaba repetir la ANTERIOR.
 * Con 20 respuestas por etapa, el niño podía ver la misma pregunta varias veces
 * en un día y aprobar de memoria. Aquí se evita cualquier pregunta ya vista en
 * la sesión, con un número acotado de intentos para no colgarse si un banco es
 * pequeño (por ejemplo, un refuerzo de spelling de pocas palabras): en ese caso
 * se acepta la repetición antes que quedarse sin pregunta.
 *
 * Kotlin puro: lo verifica tools/harness/VarietyTest.
 */
object SessionVariety {
    const val TRIES = 12

    fun <T> nextDistinct(asked: Set<String>, key: (T) -> String, tries: Int = TRIES, make: () -> T): T {
        var candidate = make()
        repeat(tries) {
            if (key(candidate) !in asked) return candidate
            candidate = make()
        }
        return candidate
    }
}
