import com.controlparental.kioscosuave.ChallengeEngine
import com.controlparental.kioscosuave.CountingAid
import com.controlparental.kioscosuave.MathQuestion

/** Run with the pure Kotlin engine, without Android or a speech engine. */
fun main() {
    check(CountingAid(30, 8, false).let { it.firstCapacity == 35 && it.secondCapacity == 10 })
    repeat(100) {
        for (word in listOf("blue", "bee", "Blue", "butterfly")) {
            val bank = com.controlparental.kioscosuave.SpellingLetters.bank(word)
            check(bank.size == word.length + 3)
            word.toSet().forEach { letter -> check(bank.count { it == letter } >= word.count { it == letter }) }
        }
    }
    check(com.controlparental.kioscosuave.SpellingLetters.answer(listOf('b', 'l', 'u', 'e')) == "B-L-U-E")
    check(com.controlparental.kioscosuave.SpellingLetters.answer(listOf('b', 'e', 'l', 'u')) != "B-L-U-E")
    val letters = com.controlparental.kioscosuave.SpellingLetters
    check(letters.reviewSpeech("blue") == "bee, el, you, ee, blue.")
    check(letters.reviewSpeech("cat") == "see, ay, tee, cat.")
    check(letters.reviewSpeech("dog") == "dee, oh, jee, dog.")
    check(letters.reviewSpeech("bee") == "bee, ee, ee, bee.")
    check(letters.reviewSpeech("fish") == "eff, eye, ess, aitch, fish.")
    check(letters.reviewSpeech("Blue") == "bee, el, you, ee, Blue.")
    check(('a'..'z').all { letters.letterName(it).length > 1 })
    check(letters.letterName('A') == "ay")

    check(ChallengeEngine.optionSpeech("🧥") == "jacket")
    check(ChallengeEngine.optionSpeech("👮") == "police officer")
    check(ChallengeEngine.optionSpeech("🔵") == "blue circle")
    check(ChallengeEngine.optionSpeech("3 + 1 = 4") == "3 plus 1 equals 4")
    check(ChallengeEngine.optionSpeech("B") == "B")
    check(ChallengeEngine.optionSpeech("no") == "no")
    val spanish = Regex("[¿¡áéíóúñ]|\\b(Cuenta|Ejemplo|Hay|Quedan|Pronunciación)\\b")
    val generators = listOf("countObjects", "addObjects", "subObjects", "whichSumShown",
        "moreOrLess", "numberSequence", "patternNext", "biggerNumber", "schoolOperation", "ordinalPlace")
    for (name in generators) {
        val method = ChallengeEngine::class.java.getDeclaredMethod(name).apply { isAccessible = true }
        repeat(200) {
            val q = method.invoke(ChallengeEngine) as MathQuestion
            check(q.answer in q.options)
            check(q.options.distinct().size == q.options.size)
            val text = (listOf(q.question, q.example.title) + q.steps + q.example.lines + q.options).joinToString("\n")
            check(spanish.containsMatchIn(text) && "¿" in q.question) { "$name needs a Spanish prompt: $text" }
            if (name == "addObjects" || name == "whichSumShown") check(" + " in q.question)
            if (name == "subObjects") check(" − " in q.question)
            if (name == "schoolOperation") {
                val aid = checkNotNull(q.countingAid)
                check(aid.first in 11..30 && aid.second in 2..19)
                check(aid.firstCapacity - aid.first in 1..5 && aid.secondCapacity - aid.second in 1..5)
                val expected = if (aid.subtract) aid.first - aid.second else aid.first + aid.second
                check(q.answer == expected.toString())
                check(expected in 1..40)
            }
            if (name == "moreOrLess") {
                check(q.question.startsWith("¿Hay "))
                check(q.options == listOf("sí", "no"))
                val rows = q.question.lines().filter { it.isNotBlank() }.drop(1)
                val counts = rows.map { it.trim().split(" ").size }
                check(q.comparisonCounts == (counts[0] to counts[1]))
                check(rows.all { row -> row.split(" ").all { it == "🎈" } })
                val yes = if (q.question.startsWith("¿Hay más")) counts[0] > counts[1]
                    else counts[0] < counts[1]
                check(q.answer == if (yes) "sí" else "no")
            }
        }
    }
    repeat(500) {
        val spelling = ChallengeEngine.randomEnglish(starter = true, starterSpelling = true)
        check(spelling.visualWord != null)
        for (q in listOf(ChallengeEngine.randomEnglish(starter = true), spelling,
            ChallengeEngine.randomEnglish(starter = true, spellingLetter = 'B'),
            ChallengeEngine.randomEnglish(starter = true, spellingWords = listOf("sun", "top", "bee")))) {
            check(q.correctAnswer in q.options)
            check(!spanish.containsMatchIn("${q.instruction} ${q.question} ${q.explanation}"))
        }
        val olderSpelling = ChallengeEngine.randomEnglish(spellingLetter = 'B')
        check(spanish.containsMatchIn(olderSpelling.question) || olderSpelling.instruction.startsWith("Completa"))
    }
    val olderMath = ChallengeEngine::class.java.getDeclaredMethod("opAddition").apply { isAccessible = true }
    check((olderMath.invoke(ChallengeEngine) as MathQuestion).question.startsWith("¿Cuánto es"))
    println("PASS: 2,000 Spanish starter math and 2,000 English/spelling exercises.")
}
