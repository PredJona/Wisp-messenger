# Informe de implantación de CI y DevSecOps

**3 de diciembre de 2026 · WISP Messenger · PR #2 hacia `master`**

## 1. Resumen ejecutivo

La rama de infraestructura incorpora una validación automática de PR con un check obligatorio, **WISP Quality Gate**. En local pasaron la compilación Java 21, seis pruebas JUnit y 22 de Vitest. El ruleset de `master` exige el gate y revisión humana. La aplicación sigue en desarrollo y la entrega a producción depende de que el equipo implemente el servidor.

## 2. Estado inicial

En `a42564e`, `master` era la rama predeterminada y había incorporado `feature/messaging-system` mediante el PR #1. `main` tenía historial independiente. Había siete clases Java, seis módulos ES, dos demostraciones HTML y dos PDF académicos. Maven producía un JAR de los modelos y esqueletos sin ejecutar pruebas. Faltaban el servidor operativo, la persistencia y el pipeline. [Auditoría y plan](ARCHITECTURE.md)

## 3. Arquitectura implementada

GitHub Actions ejecuta Java, JavaScript, validación de workflows y seguridad en paralelo. El gate exige sus resultados, confirmación de los workflows reutilizables y métricas de las suites de esa misma ejecución. Publica un resumen y conserva los informes durante siete días. [Arquitectura](ARCHITECTURE.md) · [Operación](PIPELINE.md)

## 4. Archivos creados

| Grupo | Archivos |
|---|---|
| GitHub | `.github/workflows/ci.yml`, `quality.yml` y `security.yml` en el mismo directorio, `.github/CODEOWNERS`, `.github/dependabot.yml`, `.github/pull_request_template.md`, `.github/rulesets/production.json` |
| Calidad y pruebas Java | `config/checkstyle/checkstyle.xml`, `config/spotbugs-exclude.xml`, `src/test/java/com/wisp/modelo/InicializacionTest.java` |
| Calidad y pruebas JavaScript | `package.json`, `package-lock.json`, `eslint.config.js`, `vitest.config.js`, `scripts/check-frontend-syntax.js`, `tests/frontend/app.test.js`, `conexion.test.js`, `datos.test.js` y `socket-simulado.js` en el directorio de pruebas |
| Herramientas CI | `scripts/ci/metrics.py`, `scripts/ci/install-scanner.sh`, `scripts/ci/check-codeql.py` |
| Guías y exclusiones de Git | `.gitignore`, `README.md` y, en `Docs/devops/`, `ARCHITECTURE.md`, `PIPELINE.md`, `SECURITY.md`, `CONTRIBUTING.md`, `DEPLOYMENT.md` y este informe |

## 5. Archivos existentes modificados

El cambio respecto a la base modifica `pom.xml` para incorporar Surefire, JUnit, JaCoCo, Checkstyle y SpotBugs y fijar la versión del compilador. Los modelos, servicios, módulos ES, páginas manuales y PDF se conservaron.

## 6. Workflows implementados

| Workflow | Disparador y alcance |
|---|---|
| `ci.yml` | PR abierto, actualizado, reabierto o listo para revisión, push a `master` y ejecución manual. Compila y prueba ambas partes, agrega métricas y decide el gate. |
| `quality.yml` | Llamada desde CI. Ejecuta actionlint sobre los archivos de Actions. |
| `security.yml` | Llamada desde CI. Ejecuta CodeQL Java/JavaScript, Gitleaks y Trivy Maven/npm. |

## 7–9. Compilación, pruebas y cobertura verificadas

| Validación local | Resultado |
|---|---|
| Backend | Java 21 y Maven 3.9.16 compilaron el código, generaron el JAR y completaron `verify`. JUnit ejecutó 6/6 casos de inicialización de modelos y configuración del servidor. |
| Calidad Java | JaCoCo cubrió 28/51 líneas (54,90 %). Pasaron Checkstyle y SpotBugs con el filtro de los 24 campos documentados. En copias de prueba, una suite vacía, un umbral del 55 % y un campo adicional sin uso hicieron fallar el control correspondiente. |
| Frontend | Node 24.22.3 comprobó sintaxis en los seis módulos. ESLint terminó sin advertencias ni errores y Vitest pasó 22/22 casos. Incluyen sesiones simuladas, mensajes por conversación y los cinco reintentos WebSocket con reloj controlado. |
| Cobertura V8 | Líneas 98,17 %, sentencias 98,18 %, ramas 98,46 %, funciones 95,74 %. Se generaron HTML y JSON de cobertura y XML de Vitest. |
| Workflows | actionlint terminó con código cero sobre los tres YAML. |

Los umbrales y las excepciones de herramientas tienen un seguimiento específico. [Línea base de calidad](PIPELINE.md)

## 10. Hallazgos de seguridad

Gitleaks revisó diez commits y el árbol de trabajo y no notificó secretos. Trivy obtuvo cero vulnerabilidades HIGH o CRITICAL en el lockfile npm y en el SBOM Maven de ocho componentes. La consulta de npm durante la instalación informó cero vulnerabilidades y las 152 entradas con URL del lockfile apuntaban al registro público e incluían integridad. Estas cifras corresponden al proyecto y a las bases de datos del análisis efectuado. El estado de CodeQL para cada revisión se consulta en los checks del PR. [Política y umbrales](SECURITY.md)

## 11. Configuración de GitHub y verificaciones pendientes

La API confirmó el ruleset activo **WISP Production Protection**, ID `28706707`, y `allow_auto_merge: true` en el repositorio. La protección de `master` exige el check, actualización contra la base, resolución de conversaciones y revisión humana. CODEOWNERS asigna rutas sensibles a cinco cuentas con escritura comprobada. Para el PR inicial, GitHub usa las reglas de propietarios de la rama base, por lo que corresponde solicitar revisión independiente.

En la ejecución 47229168042 aprobaron los diez checks, incluidos Java, JavaScript, actionlint, Gitleaks, Trivy, ambos lenguajes de CodeQL y WISP Quality Gate. Cada nuevo commit debe pasar su propia ejecución. La aprobación humana y la fusión permanecen a cargo del equipo. [Ejecución de GitHub Actions](https://github.com/PredJona/Wisp-messenger/actions/runs/47229168042) · [Configuración y comprobación](CONTRIBUTING.md)

## 12. Bloqueos para producción

Faltan un servidor WebSocket que acepte conexiones, el contrato de mensajes, credenciales e identidades de ambiente, hosting, TLS y pruebas cliente-servidor. El equipo debe decidir la persistencia y acordar cómo operar y restaurar los ambientes. Docker/GHCR, SBOM y procedencia de imágenes, staging, producción por digest, rollback, Prometheus y Grafana están diseñados para esa fase. [Plan de activación de CD](DEPLOYMENT.md)

## 13. Commits de implantación

| Commit | Cambio |
|---|---|
| `15ea096` | Gobernanza y revisión de contribuciones |
| `b609a93` | Pruebas y controles de calidad Java y JavaScript |
| `d861605` | Workflows de CI y seguridad y decisión del gate |
| `e934632` | Arquitectura, operación y requisitos de entrega |
| `ae31230` | Fallo explícito al registrar Gitleaks un error interno |

## 14. Pull Request

La rama publicada es `chore/devsecops-infrastructure`. El PR se abrió hacia `master` para revisión independiente. [PR #2](https://github.com/PredJona/Wisp-messenger/pull/2)

## 15. Prioridades y estado de entrega

| Estado | Resultado o siguiente acción |
|---|---|
| Implementado y verificado | La compilación, pruebas, calidad, análisis locales y configuración de la rama están comprobados con los resultados anteriores. |
| Implementado, con verificación en GitHub | **1.** Revisar todos los checks del último SHA, incluidos ambos lenguajes de CodeQL y el gate. Obtener la revisión del equipo antes de fusionar. |
| Diseñado para una fase posterior | **2.** Completar servidor, protocolo y pruebas reales entre dos clientes. Incorporar casos de prueba al resolver cada TODO y elevar los mínimos medidos. |
| Bloqueado por requisitos externos | **3.** Definir hosting, identidades y ambientes. Después validar el despliegue y rollback en staging antes de autorizar una promoción a producción. |

