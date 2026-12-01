# Arneses de verificación

Cinco programas que ejercitan la lógica de Trivium **sin emulador ni Gradle**.

Encontraron **7 bugs reales** que habrían llegado a las tablets: respuestas
fuera de las opciones, distractores que colapsaban dejando el ejercicio
resoluble por descarte, jerarquías visuales que el diseño afirmaba pero el
código no cumplía.

| Arnés | Qué verifica |
|---|---|
| `GenSmokeTest` | 31,200 ejercicios: la respuesta está entre las opciones, hay 4 y no se repiten |
| `MemoryTest` | Simulación de 40 días: intervalos crecientes, lo flojo se practica más, el formato rota |
| `ValidatorTest` | 15 casos de narrativa de IA: acepta lo válido, rechaza lo que cambia números o regala la respuesta |
| `GuideTest` | Guías: emparejan sin duplicar, la urgencia escala, no monopolizan la sesión |
| `LiteracyTest` | Alfabetización de 1º: clave única, sílabas sin ambigüedad, evidencia en el texto, progresión por dominio, refuerzo y recuperación tras cerrar. Sale con código de error si falla |
| `LongReadingTest` | Lecturas de secundaria: 500–800 palabras, 6–8 preguntas con los seis tipos de comprensión, una sola clave, evidencia literal en el texto, opciones de tamaño parejo, umbral 5/6·6/7·7/8, selección sin repetir y registro en memoria. Sale con código de error si falla |
| `MathOptionsTest` | Distractores de matemáticas: audita 41,600 ejercicios y falla si la respuesta se puede adivinar por magnitud, por ser la única entera o decimal, por opciones equivalentes (0.5 y 1/2) o por cantidades imposibles (5.4 galletas). Con el argumento `audit` solo informa |
| `EnglishGuideTest` | Inglés: cada una de las 17 unidades tiene su guía, cada ejercicio recibe la de su tema (no la general de tiempos verbales), y la guía no contiene la oración resuelta ni la palabra que se pregunta |
| `PrimaryMathOptionsTest` | La misma revisión de distractores sobre 18,000 ejercicios de 1º y primaria |
| `KioskGuardTest` | Guardián del kiosco: qué pantallas de Ajustes se cierran (app de inicio, accesibilidad, info de Trivium, desinstalar, fecha y hora), que el resto de Ajustes siga libre, y cuándo se reporta el estado de las protecciones al panel |
| `VarietyTest` | Mate e Inglés con 20 por etapa: simula sesiones completas y exige cero preguntas repetidas; el repaso de inglés sale del mismo nivel y después de agotar la lección del día |
| `MetricsTest` | Las dos tablets reales × 2 orientaciones × 2 densidades: nada se desborda |

## Por qué están aquí y no en `src/test/`

Porque funcionan **hoy**, sin tocar la configuración del build.

Todo lo que ejercitan —`curriculum/`, `ChallengeEngine.kt`, `ChildProfile.kt`,
`ui/AdaptiveMetrics.kt`, `ui/Level.kt`— es Kotlin puro sin dependencias de
Android, así que se compilan con el compilador de Kotlin suelto.

Convertirlos a JUnit es el siguiente paso natural (ver abajo), pero exige
añadir dependencias de test a `build.gradle.kts`, y un error ahí no rompe un
test: rompe la compilación del proyecto entero.

## Cómo ejecutarlos ahora

Desde PowerShell, en la raíz del repo. Ajusta las rutas si tu SDK está en otro
sitio:

```powershell
$java = "C:\Program Files\Android\Android Studio\jbr\bin\java.exe"
$m2 = "$env:USERPROFILE\.gradle\caches\modules-2\files-2.1"
$jars = @(
  (Get-ChildItem "$m2\org.jetbrains.kotlin\kotlin-compiler-embeddable\2.1.0\*\*.jar" | Select -First 1).FullName,
  (Get-ChildItem "$m2\org.jetbrains.kotlin\kotlin-stdlib\2.1.0\*\*.jar" | Select -First 1).FullName,
  (Get-ChildItem "$m2\org.jetbrains.kotlinx\kotlinx-coroutines-core-jvm\1.9.0\*\*.jar" | Select -First 1).FullName,
  (Get-ChildItem "$m2\org.jetbrains.kotlin\kotlin-reflect\*\*\*.jar" | Select -First 1).FullName,
  (Get-ChildItem "$m2\org.jetbrains.kotlin\kotlin-script-runtime\2.1.0\*\*.jar" | Select -First 1).FullName,
  (Get-ChildItem "$m2\org.jetbrains.intellij.deps\trove4j\*\*\*.jar" | Select -First 1).FullName,
  (Get-ChildItem "$m2\org.jetbrains\annotations\23.0.0\*\*.jar" | Select -First 1).FullName
)
$src = "android\app\src\main\java\com\controlparental\kioscosuave"
$out = "$env:TEMP\trivium-harness"

& $java -cp ($jars -join ";") org.jetbrains.kotlin.cli.jvm.K2JVMCompiler `
  "$src\ChallengeEngine.kt" "$src\ChildProfile.kt" "$src\curriculum" `
  "$src\ui\AdaptiveMetrics.kt" "$src\ui\Level.kt" `
  "tools\harness\MetricsTest.kt" `
  -classpath $jars[1] -d $out -no-stdlib

& $java -cp "$out;$($jars[1])" MetricsTestKt
```

Cambia el `.kt` y la clase final (`MetricsTestKt`, `MemoryTestKt`…) para correr
otro arnés. Cada uno tiene su propio `main()`, así que van de uno en uno.

⚠️ Desde Bash hay que exportar `MSYS2_ARG_CONV_EXCL='*'` o el classpath con `;`
se corrompe.

## Convertirlos a JUnit (pendiente)

1. En `android/app/build.gradle.kts`:
   ```kotlin
   testImplementation("junit:junit:4.13.2")
   ```
2. Mover los `.kt` a `android/app/src/test/java/com/controlparental/kioscosuave/`.
3. En cada uno: `fun main()` pasa a `@Test fun nombre()`, y los `check(cond, msg)`
   a `assertTrue(msg, cond)`.
4. `./gradlew test`

El cambio es mecánico, pero conviene hacerlo con el proyecto compilando y
verificando el build justo después.
