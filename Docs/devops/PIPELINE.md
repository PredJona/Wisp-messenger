# Ejecutar e interpretar el pipeline

## Disparadores y trabajos

`ci.yml` ejecuta la integración al abrir, actualizar, reabrir o marcar listo cualquier PR, tras un push a `master` y mediante **Actions → WISP CI → Run workflow** cuando la definición esté en la rama predeterminada. Los PR en borrador también se validan. La concurrencia cancela ejecuciones anteriores del mismo PR o referencia y tipo de evento. Los controles obligatorios se ejecutan también para cambios de documentación.

| Trabajo | Qué debe ocurrir para aprobar |
|---|---|
| Java 21 | Maven carga el POM y compila. `verify` ejecuta JUnit, genera JaCoCo y aplica sus umbrales, Checkstyle y SpotBugs. Se verifican los informes. |
| JavaScript | Node 24 instala el lockfile con `npm ci`. Pasan la sintaxis de los módulos, ESLint, los casos de Vitest y los mínimos de cobertura. Se verifican los informes. |
| E2E real | Playwright ejecuta Chromium en Windows y Linux contra Java real y SQLite temporal, con dos contextos independientes. |
| Workflow quality | El workflow reutilizable `quality.yml` valida las definiciones de Actions con actionlint. |
| Security | El workflow reutilizable `security.yml` comprueba código, secretos y dependencias. Consulta la [política de seguridad](SECURITY.md). |
| WISP Quality Gate | Espera a los cinco trabajos (incluida la matriz E2E), genera un resumen y devuelve éxito únicamente si todos devuelven `success`. |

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

Las cifras siguientes son la medición histórica previa al MVP, no el resultado de la integración actual. Consulta los reportes de cada ejecución y [MVP-STATUS](../MVP-STATUS.md) para la evidencia reciente. La suite E2E requiere JDK, Maven y Chromium; `npm run test:e2e` prepara su servidor y su base temporal. Los reportes `e2e-reports-ubuntu-24.04` y `e2e-reports-windows-latest` se conservan durante siete días.

| Métrica global | Medición inicial | Mínimo obligatorio |
|---|---:|---:|
| JaCoCo, líneas Java | 28/51 (54,90 %) | 54 % |
| Vitest, líneas | 161/164 (98,17 %) | 98 % |
| Vitest, sentencias | 162/165 (98,18 %) | 98 % |
| Vitest, ramas | 64/65 (98,46 %) | 98 % |
| Vitest, funciones | 45/47 (95,74 %) | 95 % |

JaCoCo mide los siete tipos de producción. Las pruebas ejercitan cinco constructores. Los métodos que todavía contienen TODO forman parte del denominador. En el cliente, las tres líneas pendientes están en `connection.js`: dos callbacks que solo registran eventos de mensaje/error y la salida defensiva de `registrarIntento()` después de comprobar el mismo límite. Se conservan en el informe de cobertura.

SpotBugs aplica su umbral `Default` con esfuerzo `Max`. Su filtro enumera 24 campos de los esqueletos académicos con su clase y su patrón de campo sin uso o sin lectura. Al implementar un método que use uno de ellos, retira su excepción y comprueba la clase con `mvn verify`. Checkstyle revisa fuentes y pruebas con reglas sobre imports, tabuladores, sentencias vacías, llaves y el par `equals`/`hashCode`.

Revisa métodos y ramas sin cubrir con cada funcionalidad que implemente un TODO. Sube los mínimos en el mismo PR que amplíe cobertura de forma estable. Un cambio en el instrumento o en el denominador requiere comparar el informe anterior y el nuevo y obtener revisión humana. Los mocks solo miden el cliente. La cobertura de Java incluye también los esqueletos actuales.
