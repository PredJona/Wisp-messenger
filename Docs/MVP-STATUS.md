# Integración y estabilización MVP — estado verificado

Rama de trabajo: `feature/mvp-integration` (base `0572fec`). Ejecución estrictamente local en `127.0.0.1` (`http://127.0.0.1:8000` y `ws://127.0.0.1:8080`). Publicación e integración en `master` autorizadas para el cierre del MVP; sin despliegue externo.

## Resultados verificados en esta sesión

| Suite / Control | Comando ejecutado | Resultado observado |
|---|---|---|
| Compilación, JUnit 5, JaCoCo, Checkstyle y SpotBugs | `mvn -B -ntp clean verify` + `python scripts/ci/metrics.py java` | **APROBADO** · `55/55` tests · `79.25 %` cobertura de líneas · `0` violaciones Checkstyle · `0` bugs SpotBugs |
| Instalación reproducible npm | `npm ci` | **APROBADO** · `0` vulnerabilidades reportadas |
| Sintaxis ES Modules | `npm run check:syntax` | **APROBADO** · `10` módulos verificados |
| Linter JavaScript | `npm run lint` | **APROBADO** · `0` errores y `0` advertencias |
| Pruebas unitarias y regresión JS + cobertura V8 | `npm test` + `python scripts/ci/metrics.py frontend` | **APROBADO** · `64/64` tests (`7` archivos) · `99.01 %` líneas (`98.86 %` sentencias, `98.44 %` ramas, `99.40 %` funciones) |
| Pruebas E2E reales (dos navegadores + Java + SQLite temporal) | `npm run test:e2e` + `python scripts/ci/metrics.py e2e` | **APROBADO** · `5/5` suites E2E con registro, entrega real, reinicios, deduplicación, sesión reemplazada, cierre de sesión y aislamiento entre tres cuentas + capturas en `reports/e2e/usuario-a.png` y `reports/e2e/usuario-b.png` |
| Comando único de inicio local | `mvn compile exec:java` | **APROBADO** · `WISP_READY http://127.0.0.1:8000 ws://127.0.0.1:8080`, `/api/health` `UP` y apagado limpio con código `0` |

Consulta el detalle completo de hallazgos, causas raíz y decisiones arquitectónicas en [AUDITORIA_FINAL.md](AUDITORIA_FINAL.md).

## Seguridad y CI

El run histórico `47451715609` falló por una alerta CodeQL JS de sanitización incompleta. El parser de pruebas ahora recorre los tokens sin eliminar y recombinar texto. Las dos pruebas de `python -m unittest discover -s tests/ci -v` comprueban que la política SARIF bloquea severidad 7.8 y muestra regla, archivo y línea; no sustituyen al escáner CodeQL.

El commit corregido **`301073f`** aprobó el **WISP Quality Gate** en el run [47468888643](https://github.com/PredJona/Wisp-messenger/actions/runs/47468888643): Java, JavaScript, E2E y arranque en Ubuntu/Windows, Actionlint, CodeQL Java/JS, Gitleaks y Trivy Maven/npm. Los SARIF se conservan como artefactos; el de JavaScript contiene cero hallazgos bloqueantes.

La reproducción del código antiguo `798f7d7` en el run diagnóstico [47468892925](https://github.com/PredJona/Wisp-messenger/actions/runs/47468892925) confirma un hallazgo 7.8 en `tests/frontend/ui.test.js:268`. Su fallo es evidencia de la regresión original, no del código corregido. Los commits posteriores se integran únicamente tras aprobar su propio Quality Gate.

Los comandos `mvn compile exec:java`, `npm start`, `start-wisp.bat` (Windows) y `sh ./start-wisp.sh` (Ubuntu) arrancaron con HTTP 8000, WS 8080 y SQLite aislado durante la comprobación de entrada. La aplicación conserva `data/wisp.db` como ruta predeterminada de uso normal.
