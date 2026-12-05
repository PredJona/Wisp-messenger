# Auditoría, Corrección y Estabilización Final — WISP Messenger

**Fecha:** 2026-12-04  
**Rama evaluada:** `feature/mvp-integration` (base `0572fec` sobre `master`)  
**Alcance:** Aplicación 100 % local (`127.0.0.1`, HTTP `8000`, WebSocket `8080`, SQLite `data/wisp.db`)

---

## 1. Problemas encontrados

1. **Fallo de ciclo de vida y reinicio del servidor en pruebas E2E (`RuntimeError: El servidor Java terminó antes de iniciar`)**:
   - Al detener y relanzar rápidamente `ServidorWispApp` sobre los mismos puertos o bajo procesos padre en Windows/Linux, el proceso Java podía terminar prematuramente o dejar sockets/hilos activos si no se coordinaban la señal de inicio real (`onStart`), el cierre idempotente y el canal de parada desde el proceso padre.
2. **Desacople arquitectónico entre transporte y capa de servicio**:
   - `ServidorMensajeria` invocaba directamente los DAOs mientras `SistemaMensajeria` operaba únicamente como coordinador local de sesión única en memoria, impidiendo centralizar las reglas de negocio multiusuario con persistencia real en SQLite.
3. **Pérdida de sesiones e idempotencia al reiniciar el servidor**:
   - Los tokens de sesión (`RESUME`) y el registro de `clientTempId` residían solo en mapas en memoria; tras reiniciar Java, los clientes perdían su sesión activa y un reintento de mensaje cuya confirmación `SENT` se hubiera perdido podía duplicarse en SQLite.
4. **Sesión revocada seguía aceptando comandos en un socket ya abierto**:
   - En `ServidorMensajeria`, las operaciones `USERS`, `SEND`, `ACK_DELIVERED` y `HISTORY` comprobaban solo el mapa en memoria `usuariosPorConexion` sin revalidar en `SesionDAO` si el token asociado al socket seguía vigente.
5. **Filtrado de estado entre cuentas y aceptación de `SENT` sin correlación en el cliente**:
   - En `app.js`, cambiar de usuario tras `SESSION_EXPIRED` conservaba en memoria mensajes/destinatarios pendientes de la cuenta previa, y una trama `SENT` sin `clientTempId` podía confirmar por fallback un mensaje pendiente no correlacionado.
6. **Fallos transitorios HTTP `429` en GitHub Actions (CycloneDX / Trivy)**:
   - Las descargas sin caché ni backoff ante límites de tasa (`429 Too Many Requests` / `502-504`) de Maven Central o del repositorio de bases de vulnerabilidades de Trivy provocaban fallos de infraestructura ajenos al código del proyecto.
7. **Desalineación documental**:
   - El `README.md` y documentos auxiliares aún referenciaban puertos `8080`/`8081` y modo sin contraseña ni registro, cuando la implementación estabilizada opera en `http://127.0.0.1:8000` + `ws://127.0.0.1:8080` con registro y autenticación PBKDF2 obligatoria.

---

## 2. Causas raíz

- **Ciclo de vida Java/OS**: en Windows `SIGTERM`/`TerminateProcess` no ejecuta `ShutdownHook` de la JVM, por lo que cerrar el servidor desde un lanzador externo sin un canal controlado (`WISP_SHUTDOWN` por `stdin` + `CountDownLatch` + `AtomicBoolean` idempotente en `InstanciaWisp.close()`) impedía liberar limpiamente `HttpServer` y `WebSocketServer` antes del siguiente arranque, o hacía que `main()` terminara antes de bloquearse en `cierre.await()` bajo `exec:java`. Además, `WebSocketServer.start()` es asíncrono y requiere aguardar `inicioLatch` (`onStart`/`onError`) para detectar `BindException` de forma determinista.
- **Persistencia incompleta de metadatos de sesión/envío**: `schema.sql` carecía inicialmente de tabla `sesiones` (hash SHA-256 del token + expiración) y de tabla `solicitudes_envio` que relaciona cada solicitud del remitente con un mensaje.
- **Autorización por caché de socket**: `usuariosPorConexion` actuaba como caché de transporte sin verificar la validez del token persistido cuando una sesión era revocada externamente.
- **Infraestructura CI**: `security.yml` ejecutaba `cyclonedx-maven-plugin` y `trivy` sin restaurar `~/.cache/trivy` ni reintentar errores de red transitorios (`429`).

---

## 3. Correcciones implementadas

1. **Estabilización del servidor (`ServidorWispApp`, `ServidorMensajeria`, `ServidorHttpEstatico`, `scripts/start-wisp.js`)**:
   - Bloqueo determinista en `inicioLatch` al iniciar WebSocket, propagando `IllegalStateException` inmediata si el puerto está ocupado.
   - Cierre idempotente (`AtomicBoolean cerrada` + `CountDownLatch cierre`), soporte de `mvn compile exec:java` (`http://127.0.0.1:8000` y `ws://127.0.0.1:8080` por defecto), canal privado `WISP_SHUTDOWN` por `stdin` para procesos gestionados en Windows/Linux, restricción estricta a `127.0.0.1` y validación de cabecera `Origin`.
2. **Arquitectura en capas y preservación POO (`SistemaMensajeria`, `com.wisp.demo.SistemaMensajeria`)**:
   - `SistemaMensajeria` actúa como servicio de negocio multiusuario respaldado por SQLite (`registrar`, `verificarCredenciales`, `crearSesion`, `reanudar`, `cerrarSesion`, `enviar` idempotente, `confirmarEntrega`, `historial`), delegando el modo académico en memoria a `com.wisp.demo.SistemaMensajeria` sin romper ninguna de las pruebas POO originales.
3. **Persistencia SQLite transaccional e idempotente (`schema.sql`, `SesionDAO`, `MensajeDAO`, `UsuarioDAO`, `ConexionBD`)**:
   - Tabla `sesiones` almacenando únicamente `token_hash` (SHA-256) con expiración y cascada `ON DELETE CASCADE`.
   - Tabla `solicitudes_envio` con clave primaria `(remitente_id, solicitud_id)` y referencia al mensaje. `BEGIN IMMEDIATE` agrupa mensaje y solicitud en una transacción, incluso ante reintentos concurrentes (`ResultadoEnvio(mensaje, nuevo)`).
   - Contraseñas protegidas con `PBKDF2WithHmacSHA256` (`600 000` iteraciones + salt de 16 bytes) y comparación en tiempo constante (`MessageDigest.isEqual`).
4. **Revalidación de sesión activa y aislamiento en cliente (`ServidorMensajeria`, `app.js`, `connection.js`, `reconnection.js`, `ui/*`)**:
   - Nuevo método `exigirSesionActiva(conexion)` en `ServidorMensajeria` que verifica el token en SQLite antes de `USERS`, `SEND`, `ACK_DELIVERED` y `HISTORY`, devolviendo `ERROR|SESSION_EXPIRED|...` si la sesión fue revocada.
   - Limpieza total de mensajes, temporizadores de confirmación (`15 s`), notificaciones y conversación activa en `app.js` al cerrar sesión o cambiar de usuario autenticado, e ignorado estricto de tramas `SENT` carentes de `clientTempId`.
   - Prevención de eventos tardíos procedentes de instancias `WebSocket` reemplazadas en `connection.js`, espera progresiva de reconexión (`3 s` hasta `30 s`) y formulario real de registro + inicio de sesión en la UI conservando la identidad visual de WISP.
5. **Resiliencia CI/DevSecOps (`security.yml`, `ci.yml`, `scripts/ci/retry-infrastructure.py`)**:
   - Caché de Maven y de `~/.cache/trivy` más `retry-infrastructure.py` (hasta 3 intentos con backoff `15 s` / `30 s` exclusivamente ante códigos transitorios `429`/`502`/`503`/`504`/timeouts, sin enmascarar hallazgos de seguridad), e incorporación de Playwright E2E (`ubuntu-24.04` y `windows-latest`) al **WISP Quality Gate**.

---

## 4. Archivos creados y modificados

- **Modificados**: `.github/CODEOWNERS`, `.github/workflows/ci.yml`, `.github/workflows/security.yml`, `.gitignore`, `Docs/devops/DEPLOYMENT.md`, `Docs/devops/PIPELINE.md`, `README.md`, `config/spotbugs-exclude.xml`, `eslint.config.js`, `package.json`, `package-lock.json`, `pom.xml`, `scripts/ci/metrics.py`, `src/main/java/com/wisp/aplicacion/Main.java`, `src/main/java/com/wisp/red/ServidorMensajeria.java`, `src/main/java/com/wisp/servicio/SistemaMensajeria.java`, `src/main/resources/static/js/{app,connection,messages,notifications,reconnection,users}.js`, `src/test/java/com/wisp/servicio/SistemaMensajeriaTest.java`, `tests/frontend/{app,datos}.test.js`.
- **Creados**: `src/main/resources/schema.sql`, `src/main/java/com/wisp/aplicacion/ServidorWispApp.java`, `src/main/java/com/wisp/demo/SistemaMensajeria.java`, `src/main/java/com/wisp/red/ServidorHttpEstatico.java`, `src/main/java/com/wisp/repositorio/{ConexionBD,ConversacionDAO,DatabaseInitializer,MensajeDAO,SeguridadCredenciales,SesionDAO,UsuarioDAO}.java`, `src/main/java/com/wisp/repositorio/dto/{ConversacionDTO,MensajeDTO,ResultadoEnvio,UsuarioDTO}.java`, `src/main/resources/static/{index.html,css/styles.css,assets/logo.svg,js/main.js,js/protocol.js,js/ui/dom.js,js/ui/view.js}`, `src/test/java/com/wisp/red/ServidorMensajeriaTest.java`, `src/test/java/com/wisp/repositorio/RepositorioIntegracionTest.java`, `src/test/java/com/wisp/servicio/PersistenciaServicioTest.java`, `tests/frontend/{protocol,integracion-red,regresiones-red,ui}.test.js`, `playwright.config.js`, `tests/e2e/{fixtures.js,messenger.spec.js}`, `scripts/start-wisp.js`, `scripts/ci/retry-infrastructure.py`, `start-wisp.bat`, `start-wisp.sh`, `Docs/{PROTOCOL.md,MVP-STATUS.md,PLAN_ESTABILIZACION.md,AUDITORIA_FINAL.md}`.

---

## 5. Decisiones arquitectónicas

- **SQLite como única fuente de verdad persistente**: usuarios, conversaciones, mensajes y solicitudes idempotentes (`solicitudes_envio`) y sesiones activas (hash SHA-256 de tokens) viven en SQLite con `WAL` y `FOREIGN KEYS = ON`, permitiendo reiniciar el proceso Java sin perder historial ni sesiones.
- **Separación limpia POO / Servicio / Transporte**: `ServidorMensajeria` traduce tramas `|` + Base64URL y gestiona sockets concurrentes; `SistemaMensajeria` aplica validaciones de negocio y autorización; los modelos POO representan las entidades del dominio; los DAOs encapsulan SQL parametrizado.
- **Entrega real verificable**: `SEND` persiste siempre en estado `ENVIADO`; únicamente un `ACK_DELIVERED` autenticado del destinatario legítimo promueve el mensaje a `ENTREGADO` y emite `MESSAGE_STATUS`.
- **Ejecución local sin dependencias externas**: se emplea `com.sun.net.httpserver.HttpServer` del JDK 21 con hilos virtuales para servir el frontend desde el mismo proceso `mvn compile exec:java`, evitando servidores separados o servicios externos.

---

## 6. Resultados reales de las pruebas

Ejecutadas localmente sobre `feature/mvp-integration` el `2026-12-04`:

1. **`mvn -B -ntp clean verify` + `python scripts/ci/metrics.py java`**:
   - `55/55` pruebas JUnit 5 aprobadas (`0` fallos, `0` errores, `0` omitidos).
   - Cobertura de líneas JaCoCo: **`79.25 %`** (umbral mínimo obligatorio `>= 54 %`).
   - Checkstyle: **`0` violaciones**.
   - SpotBugs (`effort=Max`, `threshold=Default`, filtro vacío): **`0` bugs / `0` errores**.
2. **`npm ci`**:
   - Instalación limpia desde `package-lock.json` con **`0` vulnerabilidades**.
3. **`npm run check:syntax` y `npm run lint`**:
   - `10` módulos ESM con sintaxis válida y **`0` errores / `0` advertencias** en ESLint.
4. **`npm test` + `python scripts/ci/metrics.py frontend`**:
   - `64/64` pruebas Vitest aprobadas en `7` archivos de prueba.
   - Cobertura V8 global: **`99.01 %` líneas**, **`98.86 %` sentencias**, **`98.44 %` ramas**, **`99.40 %` funciones** (superando todos los umbrales `98/98/95/98`).
5. **`npm run test:e2e` + `python scripts/ci/metrics.py e2e` (Playwright + Chromium + Java real + SQLite temporal)**:
   - `5/5` suites E2E aprobadas (`30.0 s`), verificando: registro de dos usuarios, sesión simultánea, envío A→B y respuesta B→A en vivo, emojis/Unicode y prevención XSS, persistencia al recargar y al cerrar el navegador, envío a usuario desconectado y entrega al reconectar, apagado/reinicio del servidor Java, reconexión automática de ambos clientes, ausencia de duplicados ante reintentos con el mismo `clientTempId`, rechazo de credenciales incorrectas (usuario inexistente y clave errónea), rechazo de comandos sin sesión y de tokens falsificados, rechazo de tramas inválidas y auto-mensajes, layout responsive móvil (`390x844` + navegación volver), cero `pageerror` en consola y liberación comprobada de puertos TCP tras el cierre.
   - Capturas generadas: `reports/e2e/usuario-a.png` y `reports/e2e/usuario-b.png`.
6. **`mvn compile exec:java`**:
   - Arranque verificado en `http://127.0.0.1:8000` y `ws://127.0.0.1:8080`, `/api/health` devolviendo `{"status":"UP","wsPort":8080,"authRequired":true}`, HTML principal servido en `/` y apagado limpio con código de salida `0`.

---

## 7. Problemas pendientes

- Sin bloqueos conocidos en el código verificado: el commit `301073f` aprobó todos los controles del [run 47468888643](https://github.com/PredJona/Wisp-messenger/actions/runs/47468888643), incluidos CodeQL Java/JS, Trivy, Gitleaks, Actionlint y las suites E2E/arranque en Ubuntu y Windows. El run histórico `47451715609` permanece fallido; su corrección se acredita con esta nueva ejecución. Cada commit posterior requiere su propio Quality Gate antes de integrarse.

---

## 8. Riesgos conocidos

- **Exposición de red no prevista**: el sistema rechaza enlaces fuera de `127.0.0.1` porque carece de TLS nativo (`https`/`wss`) y de gestión distribuida de sesiones; no debe exponerse a redes públicas sin un proxy inverso TLS y endurecimiento adicional.
- **Límites de alcance funcional**: la transferencia binaria de archivos adjuntos, estados de lectura (`Leído`), chats grupales y recuperación de contraseñas olvidadas no forman parte de esta entrega.
- **Un único socket activo por cuenta**: iniciar sesión con la misma cuenta en una segunda ventana cierra ordenadamente la conexión previa de esa cuenta (`Sesión iniciada en otra ubicación`) para mantener consistencia de presencia y entrega.

## 9. Correcciones del cierre definitivo

- **CodeQL JS:** el run `47451715609`, job `145454902529`, informa `js/incomplete-multi-character-sanitization`. El parser de `tests/frontend/ui.test.js` eliminaba comentarios y atributos con reemplazos que podían recombinar fragmentos. Ahora consume tokens por posición sin reconstruir HTML; las regresiones incluyen comentarios anidados, truncados e intercalados. El run original no publicó SARIF ni code scanning. La reproducción del commit `798f7d7` en el run [47468892925](https://github.com/PredJona/Wisp-messenger/actions/runs/47468892925) recuperó el SARIF: **`tests/frontend/ui.test.js:268`, severidad 7.8, un hallazgo**. La eliminación de comentarios con `.replace(/<!--[\s\S]*?-->/g, "")` podía recombinar fragmentos. El SARIF del commit corregido `301073f`, run [47468888643](https://github.com/PredJona/Wisp-messenger/actions/runs/47468888643), registra **cero hallazgos bloqueantes en JavaScript**. Se conserva el umbral de 7.0 y se archivan los informes completos. La ejecución diagnóstica del código antiguo falla deliberadamente y no representa el estado del código corregido.
- **Cambio de sesión:** cierre WebSocket `4001` al abrir otra sesión de la misma cuenta. El cliente vuelve al formulario sin iniciar un bucle de reconexiones. Logout y cambio de cuenta limpian temporizadores y almacenamiento asociados.
- **Revocación y carreras de cierre:** revalidación de la sesión del destinatario antes de `MESSAGE`; envío tolerante a sockets cerrados para que perder `SENT` no interrumpa una entrega ya persistida. El arranque interrumpido detiene los sockets antes de restaurar el indicador de interrupción.
- **SQLite anterior:** migración aditiva de `usuarios.password_hash`. Preserva cuentas antiguas, pero una cuenta sin hash no obtiene una contraseña inventada ni puede autenticarse; debe usarse una cuenta nueva. No hay recuperación de contraseñas en este MVP.
- **Evidencia adicional:** 55 pruebas JUnit, 64 Vitest, cinco E2E y dos pruebas de la política SARIF. Playwright verifica perfil, ajustes, avisos, información, cancelación/confirmación de logout, reconexión manual, revocación de token, tercera cuenta y deduplicación después de reiniciar Java. Capturas de escritorio y móvil revisadas en `reports/e2e/`.
- **Arranque multiplataforma:** `scripts/ci/check-startup.py` comprueba Maven, npm y el wrapper de cada sistema en HTTP 8000 / WS 8080 con SQLite aislado. La limpieza de este smoke test termina exclusivamente su árbol de procesos; el cierre ordenado Java y liberación de ambos puertos se comprueban en la fixture E2E.

Las páginas académicas `prueba.html` y `prueba-app.html` se mantienen separadas del flujo principal; no son la interfaz del MVP ni evidencia de mensajería real.
