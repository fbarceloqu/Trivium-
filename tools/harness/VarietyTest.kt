import com.controlparental.kioscosuave.ChallengeEngine
import com.controlparental.kioscosuave.ChildProfile
import com.controlparental.kioscosuave.Difficulty
import com.controlparental.kioscosuave.GradeLevel
import com.controlparental.kioscosuave.SessionVariety
import com.controlparental.kioscosuave.curriculum.Curriculum
import com.controlparental.kioscosuave.curriculum.StudySession
import kotlin.system.exitProcess

/**
 * Mate e Inglés con 20 respuestas por etapa: se simulan sesiones completas tal
 * como las arma la pantalla (siguiente pregunta + SessionVariety) y se mide
 * cuántas preguntas se repiten dentro de una misma sesión.
 */
private var fallas = 0
private fun check(cond: Boolean, msg: String) {
    if (!cond) { println("  FALLA: $msg"); fallas++ }
}

/** Una sesión de [n] preguntas; devuelve las preguntas en el orden en que salieron. */
private fun <T> session(n: Int, key: (T) -> String, first: () -> T, next: (String, Set<String>) -> T): List<String> {
    val asked = LinkedHashSet<String>()
    var q = first()
    val out = ArrayList<String>()
    repeat(n) {
        out += key(q); asked += key(q)
        val seen = asked.toSet()
        val prev = key(q)
        q = SessionVariety.nextDistinct(seen, key) { next(prev, seen) }
    }
    return out
}

private fun report(label: String, sessions: List<List<String>>, maxRepeats: Int) {
    val repeats = sessions.map { it.size - it.distinct().size }
    val worst = repeats.max()
    val avg = repeats.average()
    println("  %-34s sesiones=%d · repetidas por sesión: media %.2f, peor %d".format(label, sessions.size, avg, worst))
    check(worst <= maxRepeats, "$label: hasta $worst preguntas repetidas en una sesión (máximo $maxRepeats)")
}

fun main() {
    // =============================================================
    println("### 1. Cantidad por etapa ###\n")
    for (g in GradeLevel.entries) {
        val c = ChildProfile("x", g).config
        println("  ${g.label}: Mate ${c.mathWindow} (mínimo ${c.mathMinAnswers}) · Inglés ${c.englishWindow}")
    }
    val pre = ChildProfile("x", GradeLevel.PREESCOLAR).config
    val pri = ChildProfile("x", GradeLevel.PRIMARIA).config
    val sec = ChildProfile("x", GradeLevel.SECUNDARIA).config
    // Mate: 8 de las últimas 10 y al menos 20 respuestas (1-dic). Inglés: 20 (secundaria 10).
    for (c in listOf(pre, pri, sec)) check(c.mathWindow == 10 && c.mathMinAnswers == 20, "Mate: ventana 10 y mínimo 20 respuestas")
    check(pre.englishWindow == 20 && pri.englishWindow == 20 && sec.englishWindow == 10, "Inglés: 20 (secundaria 10)")
    check((20 * 8 + 9) / 10 == 16 && (10 * 8 + 9) / 10 == 8, "80 %: 16 de 20 y 8 de 10")

    // =============================================================
    println("\n### 2. Matemáticas: preguntas repetidas en una sesión de 20 ###\n")
    val runs = 150
    for ((label, d) in listOf("1º de primaria (STARTER)" to Difficulty.STARTER, "Primaria (EASY)" to Difficulty.EASY)) {
        report(label, List(runs) {
            session(20, { it.question }, { ChallengeEngine.generateMath(d) }) { prev, _ -> ChallengeEngine.generateMath(d, prev) }
        }, maxRepeats = 0)
    }
    report("Secundaria (memoria)", List(runs) {
        val s = StudySession(Curriculum.sec1Math, emptyMap())
        session(20, { it.question }, { s.nextQuestion()!! }) { _, _ -> s.nextQuestion()!! }
    }, maxRepeats = 0)

    // =============================================================
    println("\n### 3. Inglés: preguntas repetidas en una sesión ###\n")
    var practiceSpelling = false
    report("1º de primaria (dibujos + spelling)", List(runs) {
        session(20, { it.question }, { ChallengeEngine.randomEnglish(starter = true) }) { prev, seen ->
            practiceSpelling = !practiceSpelling
            ChallengeEngine.randomEnglish(starter = true, exclude = prev, starterSpelling = practiceSpelling, avoid = seen)
        }
    }, maxRepeats = 0)
    report("Primaria (lección del día)", List(runs) {
        session(20, { it.question }, { ChallengeEngine.randomEnglish() }) { prev, seen ->
            ChallengeEngine.randomEnglish(exclude = prev, avoid = seen)
        }
    }, maxRepeats = 0)
    report("Secundaria (lección del día)", List(runs) {
        session(10, { it.question }, { ChallengeEngine.randomEnglish(advanced = true) }) { prev, seen ->
            ChallengeEngine.randomEnglish(advanced = true, exclude = prev, avoid = seen)
        }
    }, maxRepeats = 0)

    // El repaso, cuando se agota la lección, sale del MISMO nivel.
    val basicQuestions = ChallengeEngine.englishUnits(advanced = false).flatMap { it.bank }.map { it.question }.toSet()
    repeat(60) {
        val s = session(20, { it.question }, { ChallengeEngine.randomEnglish() }) { prev, seen ->
            ChallengeEngine.randomEnglish(exclude = prev, avoid = seen)
        }
        check(s.all { it in basicQuestions }, "primaria recibió ejercicios de gramática de secundaria")
    }
    // La lección del día sigue mandando: primero se agotan sus ejercicios.
    val todayTitle = ChallengeEngine.todaysEnglishUnitTitle(false)
    val today = ChallengeEngine.englishUnits(false).first { it.title == todayTitle }.bank.map { it.question }.toSet()
    repeat(60) {
        val s = session(20, { it.question }, { ChallengeEngine.randomEnglish() }) { prev, seen ->
            ChallengeEngine.randomEnglish(exclude = prev, avoid = seen)
        }
        check(s.take(today.size).all { it in today }, "salió repaso antes de terminar la lección de hoy («$todayTitle»)")
    }

    // Un refuerzo de spelling con pocas palabras puede repetir, pero no debe colgarse.
    val tiny = session(20, { it.question }, { ChallengeEngine.randomEnglish(spellingWords = listOf("sun", "sea")) }) { prev, seen ->
        ChallengeEngine.randomEnglish(spellingWords = listOf("sun", "sea"), exclude = prev, avoid = seen)
    }
    check(tiny.size == 20, "un banco pequeño debe seguir dando preguntas")
    println("  refuerzo de 2 palabras: ${tiny.distinct().size} preguntas distintas en 20 (se permite repetir)")

    println(if (fallas == 0) "\nPASS: Mate e Inglés con 20 por etapa y sin preguntas repetidas en la sesión."
            else "\n$fallas FALLAS")
    if (fallas != 0) exitProcess(1)
}
