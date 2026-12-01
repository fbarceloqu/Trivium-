import com.controlparental.kioscosuave.curriculum.Curriculum
import com.controlparental.kioscosuave.curriculum.ExerciseFormat
import com.controlparental.kioscosuave.curriculum.SkillState
import com.controlparental.kioscosuave.curriculum.StudySession
import kotlin.random.Random

/**
 * Simulador para DECIDIR la regla de aprobación de Mate: con la memoria real de
 * una alumna (TRIVIUM_MEMORY, fuera del repo) y su precisión por habilidad, mide
 * cuántas respuestas necesita para aprobar con cada regla. No es una prueba:
 * solo informa.
 *
 * Uso (PowerShell): $env:TRIVIUM_MEMORY = "<trivium_memory.xml sacado de la
 * tablet con run-as>"; luego el arnés normal con PassRuleSim.kt.
 *
 * Hallazgo (dic-2026): con una alumna de ~43 % de acierto histórico, 16 de 20
 * aprobaba el 5 % de los días y 8 de 10 el 76 %. Rotar habilidades para no
 * repetir la que falla empeoraba en todas las reglas, por eso no se usa.
 */
private fun loadMemory(path: String): Map<String, SkillState> {
    val raw = java.io.File(path).readText().substringAfter("name=\"skills_v1\">").substringBefore("</string>")
        .replace("&quot;", "\"").replace("&amp;", "&")
    val out = HashMap<String, SkillState>()
    Regex(""""(sec1\.[^"]+)":\{([^}]*)\}""").findAll(raw).forEach { m ->
        val b = m.groupValues[2]
        fun num(k: String) = Regex(""""$k":(-?[0-9.E]+)""").find(b)?.groupValues?.get(1)?.toDouble() ?: 0.0
        val rf = Regex(""""rf":\[([^\]]*)]""").find(b)?.groupValues?.get(1).orEmpty()
            .split(",").mapNotNull { n -> runCatching { ExerciseFormat.valueOf(n.trim().trim('"')) }.getOrNull() }
        out[m.groupValues[1]] = SkillState(m.groupValues[1], num("p").toInt(), num("c").toInt(), num("st").toInt(),
            num("l").toInt(), num("last").toLong(), num("due").toLong(), num("iv").toFloat(), num("e").toFloat().takeIf { it > 0 } ?: 2.3f, rf)
    }
    return out
}

private data class Rule(val label: String, val window: Int, val need: Int, val minTotal: Int)

fun main() {
    val mem = loadMemory(System.getenv("TRIVIUM_MEMORY") ?: error("falta TRIVIUM_MEMORY"))
    // Precisión de cada habilidad = la de su historial (lo más realista disponible).
    val acc = mem.mapValues { (_, s) -> if (s.practices > 0) s.accuracy.toDouble() else 0.5 }
    val rules = listOf(
        Rule("16 de las últimas 20 (actual)", 20, 16, 20),
        Rule("8 de las últimas 10 (antes)", 10, 8, 10),
        Rule("8 de las últimas 10, mínimo 20", 10, 8, 20),
        Rule("14 de las últimas 20 (70 %)", 20, 14, 20),
        Rule("13 de las últimas 20 (65 %)", 20, 13, 20),
        Rule("12 de las últimas 20 (60 %)", 20, 12, 20)
    )
    val runs = 300
    val limit = 400
    println("Alumna real: ${mem.size} habilidades · precisión histórica ${"%.0f".format(mem.values.sumOf { it.correct } * 100.0 / mem.values.sumOf { it.practices })}%")
    println("Simulación: $runs días por regla, máximo $limit respuestas por día\n")
    println("  %-34s %10s %10s %10s".format("regla", "aprueba", "mediana", "p90"))
    for (rule in rules) {
        val answers = ArrayList<Int>()
        var passed = 0
        repeat(runs) { seed ->
            val rnd = Random(seed)
            val session = StudySession(Curriculum.sec1Math, mem, now = { 1_764_600_000_000L }, rnd = Random(seed + 7))
            val h = ArrayList<Boolean>()
            while (h.size < limit) {
                val q = session.nextQuestion() ?: break
                val ok = rnd.nextDouble() < (acc[q.skillId] ?: 0.5)
                session.record(q.skillId!!, q.format!!, ok)
                h += ok
                val recent = h.takeLast(rule.window)
                if (h.size >= rule.minTotal && h.count { it } >= rule.window && recent.size >= rule.window && recent.count { it } >= rule.need) {
                    passed++; answers += h.size; return@repeat
                }
            }
        }
        answers.sort()
        fun pct(p: Double) = if (answers.isEmpty()) "—" else answers[((answers.size - 1) * p).toInt()].toString()
        println("  %-34s %9d%% %10s %10s".format(rule.label, passed * 100 / runs, pct(0.5), pct(0.9)))
    }
}
