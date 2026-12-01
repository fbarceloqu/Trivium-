import com.controlparental.kioscosuave.curriculum.Curriculum
import com.controlparental.kioscosuave.curriculum.Gen
import com.controlparental.kioscosuave.curriculum.Sec1MathGenerator
import kotlin.math.abs
import kotlin.system.exitProcess

/**
 * Verifica con un cálculo INDEPENDIENTE que la respuesta marcada como correcta
 * lo sea, en las habilidades que más se practican: media, porcentaje de una
 * cantidad y complemento. GenSmokeTest solo comprueba que la respuesta esté
 * entre las opciones, no que sea la correcta.
 */
private var fallas = 0
private val ejemplos = ArrayList<String>()
private fun bad(msg: String) { fallas++; if (ejemplos.size < 12) ejemplos += msg }

private fun nums(s: String) = Regex("-?\\d+(?:\\.\\d+)?").findAll(s).map { it.value.toDouble() }.toList()
private fun value(ans: String) = ans.replace("$", "").replace("%", "").replace(",", "").trim().toDoubleOrNull()

fun main() {
    var checked = 0
    var skipped = 0
    val skills = mapOf(
        "sec1.est.media" to Curriculum.sec1Math.first { it.id == "sec1.est.media" },
        "sec1.pct.de_cantidad" to Curriculum.sec1Math.first { it.id == "sec1.pct.de_cantidad" },
        "sec1.pct.complemento" to Curriculum.sec1Math.first { it.id == "sec1.pct.complemento" }
    )
    for ((id, skill) in skills) for (format in skill.formats) repeat(500) {
        val q = Sec1MathGenerator.generate(skill, format) ?: return@repeat
        val a = value(q.answer)
        if (a == null) { skipped++; return@repeat }
        val text = q.question
        val expected: Double? = when (id) {
            "sec1.est.media" -> {
                // «¿Cuál es la media…? 55, 33, 87» o «registró … : 55, 76, 22». Datos tras los dos puntos o el «?».
                val m = Regex("La media de (\\d+) [^.]* es (-?\\d+(?:\\.\\d+)?)\\. Si \\d+ de ellas son ([\\d, .-]+), ").find(text)
                if (m != null) {
                    val n = m.groupValues[1].toInt(); val mean = m.groupValues[2].toDouble()
                    val known = nums(m.groupValues[3]); mean * n - known.sum()
                } else {
                    val data = text.substringAfterLast("?").ifBlank { text.substringAfterLast(":") }
                    val d = nums(data.substringAfter(":").ifBlank { data })
                    if (d.size >= 3) d.average() else null
                }
            }
            "sec1.pct.de_cantidad" -> {
                val p = Regex("(\\d+)%").find(text)?.groupValues?.get(1)?.toDouble()
                val base = Regex("de (\\d+)\\b|(\\d+) (?:alumnos|páginas|árboles)").find(text)?.let { it.groupValues[1].ifBlank { it.groupValues[2] } }?.toDouble()
                if (p != null && base != null) base * p / 100 else null
            }
            "sec1.pct.complemento" -> {
                val p = Regex("(\\d+)%").find(text)?.groupValues?.get(1)?.toDouble()
                val total = Regex("(\\d+) (?:alumnos|manzanas|personas|estudiantes|focos|huevos|piezas|boletos)").find(text)?.groupValues?.get(1)?.toDouble()
                if (p != null && total != null) total * (100 - p) / 100 else null
            }
            else -> null
        }
        if (expected == null) { skipped++; return@repeat }
        checked++
        // La media del enunciado viene redondeada a 2 decimales: al despejar el
        // dato que falta, ese redondeo se multiplica por n (hasta ~0.05).
        val tol = 0.011  // la media del dato faltante ya es exacta
        if (abs(expected - a) > tol) bad("$id/$format: «${text.replace("\n", " ").take(120)}» marcada ${q.answer}, cálculo ${Gen.fmt(expected)} · opciones ${q.options}")
        if (q.options.count { value(it)?.let { v -> abs(v - expected) < tol } == true } != 1)
            bad("$id/$format: el valor correcto ${Gen.fmt(expected)} no aparece exactamente una vez en ${q.options}")
    }
    println("comprobadas: $checked · sin poder interpretar el enunciado: $skipped")
    ejemplos.forEach { println("  FALLA: $it") }
    println(if (fallas == 0) "PASS: las respuestas marcadas como correctas lo son." else "$fallas FALLAS")
    if (fallas != 0) exitProcess(1)
}
