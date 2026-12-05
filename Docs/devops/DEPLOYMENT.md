# Alcance operativo local y lineamientos futuros

## Alcance actual: ejecución 100 % local

WISP Messenger está diseñado y configurado para ejecutarse **exclusivamente en entorno local (`127.0.0.1`)**, sin depender de Vercel, Supabase, Firebase ni servicios externos de alojamiento o bases de datos remotas.

- **Comando único de arranque**: `mvn compile exec:java` (o `npm start` / `start-wisp.bat` / `start-wisp.sh`).
- **Endpoints predeterminados**: HTTP en `http://127.0.0.1:8000` y WebSocket en `ws://127.0.0.1:8080` (`ServidorWispApp` rechaza explícitamente cualquier `WISP_HOST` distinto de `127.0.0.1`).
- **Persistencia local**: SQLite en modo WAL (`data/wisp.db`), excluida del control de versiones mediante `.gitignore`, con sesiones y solicitudes idempotentes persistidas en disco para soportar reinicios limpios del proceso Java sin pérdida de mensajes.
- **Validación continua en GitHub Actions**: los runners efímeros de Actions se utilizan únicamente para integración continua y control de calidad/seguridad (**WISP Quality Gate**: Maven `verify`, ESLint, Vitest, Playwright E2E en Linux y Windows, `actionlint`, CodeQL, Gitleaks y Trivy con caché y reintentos acotados ante errores transitorios HTTP `429`/`5xx` mediante `scripts/ci/retry-infrastructure.py`). No existe ningún job de despliegue externo activo.

Consulta la evidencia completa de estabilización y pruebas en [AUDITORIA_FINAL.md](../AUDITORIA_FINAL.md) y el [protocolo WebSocket](../PROTOCOL.md).
