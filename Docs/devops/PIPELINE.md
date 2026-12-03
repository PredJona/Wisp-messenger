# Ejecutar e interpretar el pipeline

## Disparadores y trabajos

`ci.yml` ejecuta la integración al abrir, actualizar, reabrir o marcar listo cualquier PR, tras un push a `master` y mediante **Actions → WISP CI → Run workflow** cuando la definición esté en la rama predeterminada. Los PR en borrador también se validan. La concurrencia cancela ejecuciones anteriores del mismo PR o referencia y tipo de evento. Los controles obligatorios se ejecutan también para cambios de documentación.

| Trabajo | Qué debe ocurrir para aprobar |
|---|---|
| Java 21 | Maven carga el POM y compila. `verify` ejecuta JUnit, genera JaCoCo y aplica sus umbrales, Checkstyle y SpotBugs. Se verifican los informes. |
| JavaScript | Node 24 instala el lockfile con `npm ci`. Pasan la sintaxis de los módulos, ESLint, los casos de Vitest y los mínimos de cobertura. Se verifican los informes. |
| Workflow quality | El workflow reutilizable `quality.yml` valida las definiciones de Actions con actionlint. |
| Security | El workflow reutilizable `security.yml` comprueba código, secretos y dependencias. Consulta la [política de seguridad](SECURITY.md). |
| WISP Quality Gate | Espera a los cuatro trabajos, genera un resumen y devuelve éxito únicamente si recibe los cuatro resultados `success`. |

En un PR, Actions valida el resultado de la fusión de prueba con la base. El gate emplea los resultados de su misma ejecución. Si un workflow completo no se inicia, por ejemplo por un conflicto de fusión, el check requerido queda pendiente. Actualiza la rama y espera un run del nuevo SHA. Un run cancelado o un informe de pruebas vacío no acredita el cambio.

## Evidencia

El resumen del gate indica resultados de compilación, análisis, pruebas aprobadas/total y cobertura de líneas. Un guion significa que el trabajo no pudo producir esa métrica. Los artefactos `java-reports` y `frontend-reports` están en la ejecución durante siete días. Contienen informes de Surefire, cobertura y herramientas de calidad según la fase alcanzada. Los informes pueden revelar líneas de código y datos de pruebas. Usa datos ficticios.

## Diagnóstico

| Síntoma | Comprobación local o siguiente paso |
|---|---|
| Error de compilación o release no compatible | Comprueba `mvn -v`, el JDK 21 y la primera ruta/línea de `mvn -B -ntp compile`. |
| JUnit, Checkstyle o SpotBugs interrumpen Maven | Ejecuta `mvn -B -ntp verify` y abre el primer XML que identifique la prueba, regla o clase. |
| `npm ci` rechaza el lockfile | Revisa que manifiesto y lock correspondan. Regenera el lock del cambio intencional con npm y versiona ambos. |
| Falla una prueba de conexión | Repite `npm test` y comprueba el evento y el temporizador simulados. Un navegador o un servidor local no son requisitos de la suite. |
| Baja la cobertura | Abre los informes HTML y localiza ramas o líneas nuevas sin prueba. Añade un caso observable y repite la suite. |
| Falla actionlint | Ejecuta `actionlint` desde la raíz y revisa el archivo, línea y expresión indicados. |
| Falla seguridad | Identifica el analizador y la política en el job. Un analizador sin base o sin salida válida requiere corregir el fallo y volver a ejecutar. |
| Gate pendiente tras un push | Comprueba el SHA, el estado de los jobs, aprobación de runs desde forks, conflictos con la base y la vigencia del ruleset. |

## Mantener la línea base

Revisa métodos y ramas sin cubrir con cada funcionalidad que implemente un TODO. Sube los mínimos en el mismo PR que amplíe cobertura de forma estable. Un cambio en el instrumento o en el denominador requiere comparar el informe anterior y el nuevo y obtener revisión humana. Los mocks solo miden el cliente. La cobertura de Java incluye también los esqueletos actuales.
